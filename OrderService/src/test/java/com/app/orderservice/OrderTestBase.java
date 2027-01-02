package com.app.orderservice;

import com.app.orderservice.event.EventBus;
import com.app.orderservice.event.OutboxPublisher;
import com.app.orderservice.exception.ApiException;
import com.app.orderservice.security.SessionRegistry;
import com.app.orderservice.service.PaymentService;
import com.app.orderservice.service.Rewards;
import com.app.orderservice.service.Shop;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "CATALOG_URL=http://localhost:1", "MARKET_URL=http://localhost:1", "REWARD_URL=http://localhost:1",
        "EVENT_DELAY=PT1H"})
@Import(OrderTestBase.Fakes.class)
abstract class OrderTestBase {

    @Autowired
    PaymentService payments;

    static final long client = 30;

    static final long otherClient = 31;

    static final long firstWorker = 20;

    static final long secondWorker = 21;

    static final Map<Long, Shop.Offer> offers = new HashMap<>();

    static boolean shopDown;

    static boolean stallClosed;

    static final List<String> published = new ArrayList<>();

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        SessionRegistry testSessions() {
            return token -> true;
        }

        @Bean
        @Primary
        EventBus testBus() {
            return (type, payload) -> published.add(type + " " + payload);
        }

        // El premio 1 es del local 1 y descuenta 10 pesos; con cualquier otro no alcanzan los puntos.
        @Bean
        @Primary
        Rewards testRewards() {
            return (orderId, clientId, rewardId, amounts) -> {
                if (rewardId != 1) {
                    throw new ApiException(HttpStatus.CONFLICT, "No te alcanzan los puntos.");
                }
                return new Rewards.Redemption(1, new BigDecimal("10.00"));
            };
        }

        // Mercado 1: locales 1 y 2. La oferta 30 es de un local de otro mercado.
        @Bean
        @Primary
        Shop testShop() {
            return new Shop() {
                @Override
                public Optional<Market> market(long marketId) {
                    if (shopDown) {
                        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Sin respuesta");
                    }
                    return marketId == 1
                            ? Optional.of(new Market(new BigDecimal("25.00"),
                                    List.of(new Stall(1, true), new Stall(2, !stallClosed))))
                            : Optional.empty();
                }

                @Override
                public List<Offer> offers(List<Long> ids) {
                    return ids.stream().map(offers::get).filter(Objects::nonNull).toList();
                }

                @Override
                public Optional<Long> stallOf(long userId) {
                    if (userId == firstWorker) {
                        return Optional.of(1L);
                    }
                    return userId == secondWorker ? Optional.of(2L) : Optional.empty();
                }
            };
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.properties(registry);
    }

    @Autowired
    JdbcClient jdbc;

    @Autowired
    OutboxPublisher publisher;

    @Value("${local.server.port}")
    int port;

    @BeforeEach
    void clean() {
        shopDown = false;
        stallClosed = false;
        offers.clear();
        offer(10, 1, "Jitomate", "KILOGRAM", "32.00", true);
        offer(20, 2, "Piña", "PIECE", "40.00", true);
        offer(30, 9, "Chile", "KILOGRAM", "50.00", true);
        offer(40, 1, "Cebolla", "KILOGRAM", "20.00", false);
        published.clear();
        jdbc.sql("DELETE FROM payment_account").update();
        jdbc.sql("DELETE FROM stall_fees").update();
        jdbc.sql("DELETE FROM fee_payments").update();
        for (var table : List.of("outbox_events", "order_items", "stall_orders", "orders")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
    }

    HttpResponse<String> placeByTransfer(UUID request) throws Exception {
        var body = order(request, 1, line(10, "1", "32")).replaceFirst("\\{", "{\"paymentMethod\":\"TRANSFER\",");
        return send("POST", "/api/v1/orders", body, client());
    }

    static String withReward(long reward, String... lines) {
        var body = order(UUID.randomUUID(), 1, lines);
        return body.substring(0, body.length() - 1) + ",\"rewardId\":" + reward + "}";
    }

    HttpResponse<String> courier(long order, String action, long courier, String extra) throws Exception {
        return service("POST", "/internal/orders/" + order + "/" + action, "{\"courierId\":" + courier + extra + "}");
    }

    HttpResponse<String> service(String method, String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("X-Service-Secret", "service-test")
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        try (var http = HttpClient.newHttpClient()) {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    static void offer(long id, long stall, String name, String unit, String price, boolean available) {
        offers.put(id, new Shop.Offer(id, stall, name, unit, "FIRST", new BigDecimal(price), available));
    }

    static String line(long offer, String quantity, String price) {
        return """
                {"stallProductId":%d,"quantity":%s,"expectedPrice":%s}""".formatted(offer, quantity, price);
    }

    static String order(UUID request, long market, String... lines) {
        return """
                {"requestId":"%s","marketId":%d,"address":"Calle 5","items":[%s]}"""
                .formatted(request, market, String.join(",", lines));
    }

    HttpResponse<String> place(UUID request, long market, String... lines) throws Exception {
        return send("POST", "/api/v1/orders", order(request, market, lines), client());
    }

    long part(long order, long stall) {
        return jdbc.sql("SELECT id FROM stall_orders WHERE order_id = ? AND stall_id = ?")
                .params(order, stall).query(Long.class).single();
    }

    HttpResponse<String> act(long worker, long part, String action) throws Exception {
        return send("POST", "/api/v1/stall-orders/" + part + "/" + action, null,
                TestSupport.token(worker, "WORKER"));
    }

    void reject(long worker, long part) throws Exception {
        var response = send("POST", "/api/v1/stall-orders/" + part + "/reject", "{\"reason\":\"Sin producto\"}",
                TestSupport.token(worker, "WORKER"));
        assertThat(response.statusCode()).isEqualTo(200);
    }

    HttpResponse<String> cancel(long order, String token, String reason) throws Exception {
        var body = reason == null ? null : "{\"reason\":\"" + reason + "\"}";
        return send("POST", "/api/v1/orders/" + order + "/cancel", body, token);
    }

    HttpResponse<String> get(String path, String token) throws Exception {
        return send("GET", path, null, token);
    }

    static String client() {
        return TestSupport.token(client, "CLIENT");
    }

    static long id(String json) {
        var match = Pattern.compile("\"id\":([0-9]+)").matcher(json);
        assertThat(match.find()).as(json).isTrue();
        return Long.parseLong(match.group(1));
    }

    HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var http = HttpClient.newHttpClient()) {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
