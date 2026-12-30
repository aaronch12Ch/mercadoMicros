package com.app.orderservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.orderservice.service.PaymentService;
import com.app.orderservice.event.EventBus;
import com.app.orderservice.event.OutboxPublisher;
import com.app.orderservice.exception.ApiException;
import com.app.orderservice.security.SessionRegistry;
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
import org.junit.jupiter.api.Test;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "CATALOG_URL=http://localhost:1", "MARKET_URL=http://localhost:1", "REWARD_URL=http://localhost:1",
        "EVENT_DELAY=PT1H"})
@Import(OrderFlowTest.Fakes.class)
class OrderFlowTest {

    @Autowired
    private PaymentService payments;

    private static final long client = 30;
    private static final long otherClient = 31;
    private static final long firstWorker = 20;
    private static final long secondWorker = 21;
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
    private JdbcClient jdbc;
    @Autowired
    private OutboxPublisher publisher;
    @Value("${local.server.port}")
    private int port;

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

    @Test
    void chargesTheCatalogPriceAndSplitsByStall() throws Exception {
        var response = place(UUID.randomUUID(), 1, line(10, "1.5", "32"), line(20, "2", "40"));
        assertThat(response.statusCode()).isEqualTo(201);
        // 1.5 x 32 + 2 x 40 + 25 de envío
        assertThat(response.body()).contains("\"total\":153.00", "\"status\":\"PLACED\"", "\"deliveryCode\":\"");
        assertThat(jdbc.sql("SELECT count(*) FROM stall_orders").query(Integer.class).single()).isEqualTo(2);

        offer(10, 1, "Jitomate", "KILOGRAM", "99.00", true);
        var id = id(response.body());
        assertThat(get("/api/v1/orders/" + id, client()).body()).contains("\"unitPrice\":32.00");
    }

    @Test
    void keepsTheDeliveryPointWhenTheClientMarksIt() throws Exception {
        var body = order(UUID.randomUUID(), 1, line(10, "1", "32"));
        var half = body.replace("\"items\"", "\"latitude\":19.4,\"items\"");
        assertThat(send("POST", "/api/v1/orders", half, client()).statusCode()).isEqualTo(400);
        var outside = body.replace("\"items\"", "\"latitude\":91,\"longitude\":0,\"items\"");
        assertThat(send("POST", "/api/v1/orders", outside, client()).statusCode()).isEqualTo(400);

        var marked = body.replace("\"items\"", "\"latitude\":19.4,\"longitude\":-99.1,\"items\"");
        var response = send("POST", "/api/v1/orders", marked, client());
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).contains("\"deliveryLatitude\":19.4", "\"deliveryLongitude\":-99.1");
        var order = id(response.body());
        act(firstWorker, part(order, 1), "accept");
        act(firstWorker, part(order, 1), "ready");
        assertThat(courier(order, "take", 40, ",\"marketIds\":[1]").body())
                .contains("\"latitude\":19.4", "\"longitude\":-99.1");
    }

    @Test
    void rejectsCartsThatCannotBeSold() throws Exception {
        assertThat(place(UUID.randomUUID(), 1, line(10, "1", "31")).statusCode()).isEqualTo(409);
        assertThat(place(UUID.randomUUID(), 1, line(40, "1", "20")).statusCode()).isEqualTo(409);
        assertThat(place(UUID.randomUUID(), 1, line(99, "1", "20")).statusCode()).isEqualTo(409);
        assertThat(place(UUID.randomUUID(), 1, line(30, "1", "50")).statusCode()).isEqualTo(400);
        assertThat(place(UUID.randomUUID(), 1, line(20, "1.5", "40")).statusCode()).isEqualTo(400);
        assertThat(place(UUID.randomUUID(), 1, line(10, "0", "32")).statusCode()).isEqualTo(400);
        assertThat(place(UUID.randomUUID(), 1, line(10, "1", "32"), line(10, "1", "32")).statusCode())
                .isEqualTo(400);
        stallClosed = true;
        assertThat(place(UUID.randomUUID(), 1, line(20, "1", "40")).statusCode()).isEqualTo(409);
        shopDown = true;
        assertThat(place(UUID.randomUUID(), 1, line(10, "1", "32")).statusCode()).isEqualTo(503);
        assertThat(jdbc.sql("SELECT count(*) FROM orders").query(Integer.class).single()).isZero();
    }

    @Test
    void aRepeatedSendDoesNotDuplicateTheOrder() throws Exception {
        var request = UUID.randomUUID();
        var first = id(place(request, 1, line(10, "1", "32")).body());
        assertThat(id(place(request, 1, line(10, "1", "32")).body())).isEqualTo(first);
        var stolen = send("POST", "/api/v1/orders", order(request, 1, line(10, "1", "32")),
                TestSupport.token(otherClient, "CLIENT"));
        assertThat(stolen.statusCode()).isEqualTo(409);
        assertThat(jdbc.sql("SELECT count(*) FROM orders").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void movesThroughPreparationUntilReady() throws Exception {
        var order = id(place(UUID.randomUUID(), 1, line(10, "1", "32"), line(20, "1", "40")).body());
        var first = part(order, 1);
        var second = part(order, 2);
        assertThat(act(firstWorker, first, "ready").statusCode()).isEqualTo(409);
        assertThat(act(firstWorker, first, "accept").body()).contains("\"orderStatus\":\"PREPARING\"");
        assertThat(cancel(order, client(), null).statusCode()).isEqualTo(409);
        assertThat(act(firstWorker, first, "ready").body()).contains("\"orderStatus\":\"PREPARING\"");
        act(secondWorker, second, "accept");
        assertThat(act(secondWorker, second, "ready").body()).contains("\"orderStatus\":\"READY\"");
    }

    @Test
    void theClientDecidesAfterARejection() throws Exception {
        var order = id(place(UUID.randomUUID(), 1, line(10, "1", "32"), line(20, "1", "40")).body());
        act(firstWorker, part(order, 1), "accept");
        act(firstWorker, part(order, 1), "ready");
        var reason = "{\"reason\":\"Sin producto\"}";
        var path = "/api/v1/stall-orders/" + part(order, 2) + "/reject";
        assertThat(send("POST", path, reason, TestSupport.token(secondWorker, "WORKER")).statusCode())
                .isEqualTo(200);
        assertThat(get("/api/v1/orders/" + order, client()).body())
                .contains("\"decisionPending\":true", "\"status\":\"PREPARING\"");

        var carried = send("POST", "/api/v1/orders/" + order + "/continue", null, client());
        assertThat(carried.body()).contains("\"total\":57.00", "\"status\":\"READY\"", "\"decisionPending\":false");
    }

    @Test
    void theClientMayCancelInsteadAndARejectionOfEverythingCancels() throws Exception {
        var both = id(place(UUID.randomUUID(), 1, line(10, "1", "32"), line(20, "1", "40")).body());
        act(firstWorker, part(both, 1), "accept");
        reject(secondWorker, part(both, 2));
        assertThat(cancel(both, client(), null).body()).contains("\"status\":\"CANCELLED\"");
        assertThat(act(firstWorker, part(both, 1), "ready").statusCode()).isEqualTo(409);

        var single = id(place(UUID.randomUUID(), 1, line(10, "1", "32")).body());
        reject(firstWorker, part(single, 1));
        assertThat(get("/api/v1/orders/" + single, client()).body()).contains("\"status\":\"CANCELLED\"");
    }

    @Test
    void nobodySeesOrChangesWhatIsNotTheirs() throws Exception {
        var order = id(place(UUID.randomUUID(), 1, line(10, "1", "32")).body());
        var path = "/api/v1/orders/" + order;
        var other = TestSupport.token(otherClient, "CLIENT");
        assertThat(get(path, other).statusCode()).isEqualTo(404);
        assertThat(cancel(order, other, null).statusCode()).isEqualTo(404);
        assertThat(get("/api/v1/orders", other).body()).isEqualTo("[]");
        assertThat(act(secondWorker, part(order, 1), "accept").statusCode()).isEqualTo(404);

        var stallView = get("/api/v1/stall-orders", TestSupport.token(firstWorker, "WORKER")).body();
        assertThat(stallView).contains("Jitomate").doesNotContain("Calle 5", "deliveryCode", "total");
        var admin = TestSupport.token(1, "ADMIN");
        assertThat(get(path, admin).body()).contains("\"deliveryCode\":null");
        assertThat(cancel(order, admin, null).statusCode()).isEqualTo(400);
        assertThat(cancel(order, admin, "Fraude").statusCode()).isEqualTo(200);

        assertThat(get(path, null).statusCode()).isEqualTo(401);
        for (var role : List.of("COURIER", "WORKER")) {
            assertThat(get("/api/v1/orders", TestSupport.token(firstWorker, role)).statusCode()).isEqualTo(403);
        }
        assertThat(send("POST", "/api/v1/orders", order(UUID.randomUUID(), 1, line(10, "1", "32")), admin)
                .statusCode()).isEqualTo(403);
    }

    @Test
    void oneCourierTakesAReadyOrderAndDeliversItWithTheCode() throws Exception {
        var placed = place(UUID.randomUUID(), 1, line(10, "2", "32"));
        var order = id(placed.body());
        var code = jdbc.sql("SELECT delivery_code FROM orders WHERE id = ?").param(order).query(String.class).single();
        assertThat(courier(order, "take", 40, ",\"marketIds\":[1]").statusCode()).isEqualTo(409);
        act(firstWorker, part(order, 1), "accept");
        act(firstWorker, part(order, 1), "ready");

        assertThat(service("POST", "/internal/orders/available", "{\"marketIds\":[1]}").body())
                .contains("\"orderId\":" + order).doesNotContain("Calle 5");
        assertThat(courier(order, "take", 40, ",\"marketIds\":[2]").statusCode()).isEqualTo(404);
        assertThat(courier(order, "take", 40, ",\"marketIds\":[1]").body())
                .contains("Calle 5", "\"amount\":64.00").doesNotContain(code + "\"");
        assertThat(courier(order, "take", 41, ",\"marketIds\":[1]").statusCode()).isEqualTo(409);
        assertThat(courier(order, "pickup", 41, "").statusCode()).isEqualTo(404);
        assertThat(courier(order, "release", 40, "").statusCode()).isEqualTo(204);
        courier(order, "take", 41, ",\"marketIds\":[1]");

        var second = id(place(UUID.randomUUID(), 1, line(10, "1", "32")).body());
        act(firstWorker, part(second, 1), "accept");
        act(firstWorker, part(second, 1), "ready");
        assertThat(courier(second, "take", 41, ",\"marketIds\":[1]").body()).contains("en curso");

        var right = ",\"code\":\"" + code + "\"";
        var wrong = ",\"code\":\"" + (code.equals("0000") ? "0001" : "0000") + "\"";
        assertThat(courier(order, "complete", 41, right).statusCode()).isEqualTo(409);
        courier(order, "pickup", 41, "");
        assertThat(courier(order, "release", 41, "").statusCode()).isEqualTo(409);
        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(courier(order, "complete", 41, wrong).statusCode()).isEqualTo(409);
        }
        assertThat(courier(order, "complete", 41, right).statusCode()).isEqualTo(429);
        jdbc.sql("UPDATE orders SET code_blocked_until = now() - interval '1 second'").update();
        assertThat(courier(order, "complete", 41, right).body()).contains("\"status\":\"DELIVERED\"");
        assertThat(service("GET", "/internal/couriers/41/order", null).statusCode()).isEqualTo(404);
        assertThat(send("GET", "/internal/orders/" + order + "/tracking", null, client()).statusCode())
                .isEqualTo(403);
    }

    @Test
    void appliesARewardAndTellsWhenItMustBeReturned() throws Exception {
        var refused = send("POST", "/api/v1/orders", withReward(2, line(10, "2", "32")), client());
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(jdbc.sql("SELECT count(*) FROM orders").query(Integer.class).single()).isZero();
        publisher.publish();
        published.clear();

        var placed = send("POST", "/api/v1/orders", withReward(1, line(10, "2", "32"), line(20, "1", "40")),
                client());
        // 64 + 40 + 25 - 10
        assertThat(placed.body()).contains("\"total\":119.00", "\"discount\":10.00");
        var order = id(placed.body());
        reject(firstWorker, part(order, 1));
        assertThat(get("/api/v1/orders/" + order, client()).body()).contains("\"discount\":0");
        var carried = send("POST", "/api/v1/orders/" + order + "/continue", null, client());
        assertThat(carried.body()).contains("\"total\":65.00");
        publisher.publish();
        publisher.publish();
        assertThat(published).singleElement().asString().startsWith("REDEMPTION_CANCELLED ");
    }

    @Test
    void announcesWhatWasPaidAtEachStallOnDelivery() throws Exception {
        var placed = send("POST", "/api/v1/orders", withReward(1, line(10, "2", "32")), client());
        var order = id(placed.body());
        act(firstWorker, part(order, 1), "accept");
        act(firstWorker, part(order, 1), "ready");
        courier(order, "take", 40, ",\"marketIds\":[1]");
        courier(order, "pickup", 40, "");
        var code = jdbc.sql("SELECT delivery_code FROM orders WHERE id = ?").param(order).query(String.class).single();
        courier(order, "complete", 40, ",\"code\":\"" + code + "\"");
        publisher.publish();
        assertThat(published).singleElement().asString()
                .startsWith("DELIVERED ").contains("\"stallId\"", "54.00");
    }

    @Test
    void aTransferOrderReachesTheStallOnlyAfterTheAdministratorConfirmsIt() throws Exception {
        var admin = TestSupport.token(9, "ADMIN");
        var account = "{\"clabe\":\"%s\",\"bank\":\"Banco\",\"holder\":\"Titular\"}";
        assertThat(placeByTransfer(UUID.randomUUID()).statusCode()).isEqualTo(409);
        assertThat(send("PUT", "/api/v1/payment-account", account.formatted("032180000118359718"), admin)
                .statusCode()).isEqualTo(400);
        assertThat(send("PUT", "/api/v1/payment-account", account.formatted("032180000118359719"), client())
                .statusCode()).isEqualTo(403);
        assertThat(send("PUT", "/api/v1/payment-account", account.formatted("032180000118359719"), admin)
                .statusCode()).isEqualTo(204);

        var order = id(placeByTransfer(UUID.randomUUID()).body());
        var part = jdbc.sql("SELECT id FROM stall_orders WHERE order_id = ? ORDER BY id LIMIT 1").param(order)
                .query(Long.class).single();
        var stall = jdbc.sql("SELECT stall_id FROM stall_orders WHERE id = ?").param(part).query(Long.class)
                .single();
        var report = "/api/v1/orders/" + order + "/payment-report";
        assertThat(send("POST", report, null, client()).statusCode()).isEqualTo(200);
        assertThat(cancel(order, client(), null).statusCode()).isEqualTo(409);
        assertThat(jdbc.sql("SELECT count(*) FROM orders WHERE paid_at IS NOT NULL").query(Integer.class).single())
                .isZero();

        var confirm = "/api/v1/orders/" + order + "/payment-confirmation";
        assertThat(send("POST", confirm, null, client()).statusCode()).isEqualTo(403);
        assertThat(send("POST", confirm, null, admin).body()).contains("\"paid\":true");
        assertThat(send("POST", confirm, null, admin).statusCode()).isEqualTo(409);

        // Entregado: queda por depositar al local, y solo se marca si el monto coincide.
        jdbc.sql("UPDATE orders SET status = 'DELIVERED' WHERE id = ?").param(order).update();
        var owed = jdbc.sql("""
                SELECT SUM(ROUND(unit_price * quantity, 2)) FROM order_items WHERE stall_order_id = ?""")
                .param(part).query(java.math.BigDecimal.class).single();
        var deposit = "/api/v1/settlements/" + stall + "/deposit";
        assertThat(send("GET", "/api/v1/settlements", null, admin).body()).contains("\"monthlyFee\":200");
        assertThat(send("POST", deposit, "{\"amount\":1}", admin).statusCode()).isEqualTo(409);
        assertThat(send("POST", deposit, "{\"amount\":" + owed + "}", admin).statusCode()).isEqualTo(204);
        assertThat(send("PUT", "/api/v1/settlements/" + stall + "/fee", "{\"amount\":250}", admin).statusCode())
                .isEqualTo(204);
        assertThat(send("POST", "/api/v1/settlements/" + stall + "/fee-payment", null, admin).statusCode())
                .isEqualTo(204);
        assertThat(send("GET", "/api/v1/settlements", null, admin).body()).contains("\"feePaid\":true");
        assertThat(jdbc.sql("SELECT amount FROM fee_payments").query(Integer.class).single()).isEqualTo(250);

        // El envío se le debe al repartidor, que no cobró efectivo.
        jdbc.sql("UPDATE orders SET courier_id = 5 WHERE id = ?").param(order).update();
        var fee = jdbc.sql("SELECT delivery_fee FROM orders WHERE id = ?").param(order)
                .query(java.math.BigDecimal.class).single();
        assertThat(send("GET", "/api/v1/settlements/couriers", null, admin).body()).contains("\"courierId\":5");
        assertThat(send("POST", "/api/v1/settlements/couriers/5/deposit", "{\"amount\":" + fee + "}", admin)
                .statusCode()).isEqualTo(204);
        assertThat(send("GET", "/api/v1/settlements/couriers", null, admin).body()).isEqualTo("[]");
    }

    @Test
    void anUnreportedTransferExpires() throws Exception {
        jdbc.sql("INSERT INTO payment_account VALUES (1, '032180000118359719', 'Banco', 'Titular')").update();
        var order = id(placeByTransfer(UUID.randomUUID()).body());
        payments.expireUnpaid();
        assertThat(jdbc.sql("SELECT status FROM orders").query(String.class).single()).isEqualTo("PLACED");

        jdbc.sql("UPDATE orders SET created_at = now() - interval '31 minutes' WHERE id = ?").param(order).update();
        payments.expireUnpaid();
        assertThat(jdbc.sql("SELECT status FROM orders").query(String.class).single()).isEqualTo("CANCELLED");
    }

    private HttpResponse<String> placeByTransfer(UUID request) throws Exception {
        var body = order(request, 1, line(10, "1", "32")).replaceFirst("\\{", "{\"paymentMethod\":\"TRANSFER\",");
        return send("POST", "/api/v1/orders", body, client());
    }

    private static String withReward(long reward, String... lines) {
        var body = order(UUID.randomUUID(), 1, lines);
        return body.substring(0, body.length() - 1) + ",\"rewardId\":" + reward + "}";
    }

    private HttpResponse<String> courier(long order, String action, long courier, String extra) throws Exception {
        return service("POST", "/internal/orders/" + order + "/" + action, "{\"courierId\":" + courier + extra + "}");
    }

    private HttpResponse<String> service(String method, String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("X-Service-Secret", "service-test")
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        try (var http = HttpClient.newHttpClient()) {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private static void offer(long id, long stall, String name, String unit, String price, boolean available) {
        offers.put(id, new Shop.Offer(id, stall, name, unit, "FIRST", new BigDecimal(price), available));
    }

    private static String line(long offer, String quantity, String price) {
        return """
                {"stallProductId":%d,"quantity":%s,"expectedPrice":%s}""".formatted(offer, quantity, price);
    }

    private static String order(UUID request, long market, String... lines) {
        return """
                {"requestId":"%s","marketId":%d,"address":"Calle 5","items":[%s]}"""
                .formatted(request, market, String.join(",", lines));
    }

    private HttpResponse<String> place(UUID request, long market, String... lines) throws Exception {
        return send("POST", "/api/v1/orders", order(request, market, lines), client());
    }

    private long part(long order, long stall) {
        return jdbc.sql("SELECT id FROM stall_orders WHERE order_id = ? AND stall_id = ?")
                .params(order, stall).query(Long.class).single();
    }

    private HttpResponse<String> act(long worker, long part, String action) throws Exception {
        return send("POST", "/api/v1/stall-orders/" + part + "/" + action, null,
                TestSupport.token(worker, "WORKER"));
    }

    private void reject(long worker, long part) throws Exception {
        var response = send("POST", "/api/v1/stall-orders/" + part + "/reject", "{\"reason\":\"Sin producto\"}",
                TestSupport.token(worker, "WORKER"));
        assertThat(response.statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> cancel(long order, String token, String reason) throws Exception {
        var body = reason == null ? null : "{\"reason\":\"" + reason + "\"}";
        return send("POST", "/api/v1/orders/" + order + "/cancel", body, token);
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return send("GET", path, null, token);
    }

    private static String client() {
        return TestSupport.token(client, "CLIENT");
    }

    private static long id(String json) {
        var match = Pattern.compile("\"id\":([0-9]+)").matcher(json);
        assertThat(match.find()).as(json).isTrue();
        return Long.parseLong(match.group(1));
    }

    private HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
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
