package com.app.deliveryservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.deliveryservice.model.Availability;
import com.app.deliveryservice.model.Point;
import com.app.deliveryservice.repository.TrackingStore;
import com.app.deliveryservice.security.SessionRegistry;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "MONGO_URL=mongodb://localhost:1/test"})
@Import(DeliveryFlowTest.Fakes.class)
class DeliveryFlowTest {

    private static final long courier = 40;
    private static final Map<Long, Availability> availability = new HashMap<>();
    private static final Map<String, Point> positions = new HashMap<>();
    private static final List<String> received = new ArrayList<>();
    private static final HttpServer neighbours = neighbours();
    private static String orderStatus = "PICKED_UP";

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        SessionRegistry testSessions() {
            return token -> true;
        }

        @Bean
        @Primary
        TrackingStore testStore() {
            return new TrackingStore() {
                @Override
                public void setAvailability(long id, Availability value) {
                    availability.put(id, value);
                }

                @Override
                public Availability availability(long id) {
                    return availability.getOrDefault(id, new Availability(false, null));
                }

                @Override
                public void record(long orderId, long courierId, Point point) {
                    positions.put(orderId + ":" + courierId, point);
                }

                @Override
                public Optional<Point> current(long orderId, long courierId) {
                    return Optional.ofNullable(positions.get(orderId + ":" + courierId));
                }
            };
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.properties(registry);
        registry.add("ORDER_URL", () -> "http://localhost:" + neighbours.getAddress().getPort());
        registry.add("MARKET_URL", () -> "http://localhost:" + neighbours.getAddress().getPort());
    }

    @Value("${local.server.port}")
    private int port;

    @BeforeEach
    void clean() {
        availability.clear();
        positions.clear();
        received.clear();
        orderStatus = "PICKED_UP";
    }

    @Test
    void anAvailableCourierSeesAndTakesOrdersOfTheirZone() throws Exception {
        var token = TestSupport.token(courier, "COURIER");
        assertThat(send("GET", "/available", null, token).statusCode()).isEqualTo(409);
        assertThat(available(token, 9).statusCode()).isEqualTo(400);
        assertThat(available(token, 1).statusCode()).isEqualTo(200);

        assertThat(send("GET", "/available", null, token).body())
                .contains("Mercado Centro", "\"stallCount\":1").doesNotContain("Calle 5");
        assertThat(send("POST", "/7/take", null, token).body())
                .contains("Calle 5", "Frutas Ana", "\"amount\":64.00", "\"latitude\":19.4", "\"longitude\":-99.1");
        assertThat(received).anyMatch(body -> body.contains("\"courierId\":40") && body.contains("\"marketIds\":[3]"));
    }

    @Test
    void passesOnWhatTheOrderServiceRefuses() throws Exception {
        var token = TestSupport.token(courier, "COURIER");
        var response = send("POST", "/7/complete", "{\"code\":\"0000\"}", token);
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(response.body()).contains("no coincide");
        assertThat(send("POST", "/7/complete", "{\"code\":\"12\"}", token).statusCode()).isEqualTo(400);
        assertThat(send("POST", "/8/pickup", null, token).statusCode()).isEqualTo(503);
    }

    @Test
    void onlyTheRightPeopleSeeTheLocation() throws Exception {
        var mine = TestSupport.token(courier, "COURIER");
        var position = "{\"latitude\":17.06,\"longitude\":-96.72}";
        assertThat(send("POST", "/7/location", position, TestSupport.token(41, "COURIER")).statusCode())
                .isEqualTo(404);
        assertThat(send("POST", "/7/location", "{\"latitude\":200,\"longitude\":0}", mine).statusCode())
                .isEqualTo(400);
        assertThat(send("POST", "/7/location", position, mine).statusCode()).isEqualTo(204);

        var client = TestSupport.token(30, "CLIENT");
        assertThat(send("GET", "/7/location", null, client).body()).contains("17.06", "-96.72");
        assertThat(send("GET", "/7/location", null, TestSupport.token(1, "ADMIN")).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/7/location", null, TestSupport.token(31, "CLIENT")).statusCode()).isEqualTo(404);
        assertThat(send("GET", "/7/location", null, mine).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/available", null, client).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/7/location", null, null).statusCode()).isEqualTo(401);

        orderStatus = "DELIVERED";
        assertThat(send("GET", "/7/location", null, client).statusCode()).isEqualTo(404);
        assertThat(send("POST", "/7/location", position, mine).statusCode()).isEqualTo(409);
    }

    private HttpResponse<String> available(String token, long zone) throws Exception {
        return send("PUT", "/availability", "{\"available\":true,\"zoneId\":" + zone + "}", token);
    }

    private HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/deliveries" + path))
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

    // Hace de OrderService y de MarketService, con las mismas respuestas en JSON.
    private static HttpServer neighbours() {
        var market = """
                {"id":3,"name":"Mercado Centro","address":"Av. 1",
                 "stalls":[{"id":1,"name":"Frutas Ana","number":"7"}]}""";
        var delivery = """
                {"orderId":7,"marketId":3,"status":"READY","address":"Calle 5","latitude":19.4,"longitude":-99.1,
                 "deliveryFee":25.00,"total":89.00,
                 "stops":[{"stallId":1,"amount":64.00,"items":[{"stallProductId":10,"productName":"Jitomate",
                 "quality":"FIRST","unit":"KILOGRAM","unitPrice":32.00,"quantity":2}]}]}""";
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/internal", exchange -> {
                var path = exchange.getRequestURI().getPath();
                var request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                received.add(request);
                int status = 200;
                String body = switch (path) {
                    case "/internal/zones/1/markets" -> "[" + market + "]";
                    case "/internal/markets/3/summary" -> market;
                    case "/internal/orders/available" -> """
                            [{"orderId":7,"marketId":3,"deliveryFee":25.00,"stallCount":1,
                              "createdAt":"2026-01-01T00:00:00Z"}]""";
                    case "/internal/orders/7/take" -> delivery;
                    case "/internal/orders/7/tracking" ->
                            "{\"clientId\":30,\"courierId\":40,\"status\":\"" + orderStatus + "\"}";
                    case "/internal/orders/7/complete" -> {
                        status = 409;
                        yield "{\"status\":409,\"detail\":\"El código no coincide.\"}";
                    }
                    case "/internal/orders/8/pickup" -> {
                        status = 500;
                        yield "{}";
                    }
                    default -> {
                        status = 404;
                        yield "{}";
                    }
                };
                var bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type",
                        status == 200 ? "application/json" : "application/problem+json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
