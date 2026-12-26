package com.app.catalogservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.catalogservice.model.PriceChange;
import com.app.catalogservice.repository.PriceHistoryStore;
import com.app.catalogservice.security.SessionRegistry;
import com.app.catalogservice.service.HistoryPublisher;
import com.app.catalogservice.service.StallDirectory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "MARKET_URL=http://localhost:1", "MONGO_URL=mongodb://localhost:1/test", "HISTORY_DELAY=PT1H"})
@Import(CatalogFlowTest.Fakes.class)
class CatalogFlowTest {

    private static final long worker = 20;
    static final MemoryHistory history = new MemoryHistory();

    static class MemoryHistory implements PriceHistoryStore {

        final Map<String, PriceChange> entries = new LinkedHashMap<>();
        boolean down;

        @Override
        public void save(PriceChange change) {
            if (down) {
                throw new IllegalStateException("Mongo caído");
            }
            entries.put(change.eventId(), change);
        }

        @Override
        public List<PriceChange> find(long stallId, Long productId, int page) {
            return entries.values().stream().filter(change -> change.stallId() == stallId).toList();
        }
    }

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        SessionRegistry testSessions() {
            return token -> true;
        }

        @Bean
        @Primary
        PriceHistoryStore testHistory() {
            return history;
        }

        // El trabajador 20 atiende el local 1; el mercado 1 tiene los locales 1 y 2.
        @Bean
        @Primary
        StallDirectory testStalls() {
            return new StallDirectory() {
                @Override
                public Optional<Long> stallOf(long userId) {
                    return userId == worker ? Optional.of(1L) : Optional.empty();
                }

                @Override
                public boolean exists(long stallId) {
                    return stallId <= 2;
                }

                @Override
                public List<Long> stallsOfMarket(long marketId) {
                    return marketId == 1 ? List.of(1L, 2L) : List.of();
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
    private HistoryPublisher publisher;
    @Value("${local.server.port}")
    private int port;
    private long product;

    @BeforeEach
    void clean() throws Exception {
        history.entries.clear();
        history.down = false;
        for (var table : List.of("stall_products", "products", "categories", "outbox_events")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        var category = id(send("POST", "/api/v1/categories", "{\"name\":\"Verduras\"}", admin()).body());
        var body = """
                {"categoryId":%d,"name":"Jitomate","unit":"KILOGRAM",
                 "imageUrl":"http://cdn.test/images/a.webp"}""".formatted(category);
        product = id(send("POST", "/api/v1/products", body, admin()).body());
    }

    @Test
    void oneStallSellsBothQualitiesAtDifferentPrices() throws Exception {
        assertThat(offer(1, "FIRST", "32", worker()).statusCode()).isEqualTo(201);
        assertThat(offer(1, "SECOND", "22", worker()).statusCode()).isEqualTo(201);
        assertThat(offer(1, "FIRST", "30", worker()).statusCode()).isEqualTo(409);
        assertThat(offer(2, "FIRST", "35", admin()).statusCode()).isEqualTo(201);

        var market = send("GET", "/api/v1/markets/1/products", null, null).body();
        assertThat(market).contains("\"price\":32.00", "\"price\":22.00", "\"price\":35.00");
        assertThat(send("GET", "/api/v1/stalls/2/products", null, null).body()).doesNotContain("22.00");
    }

    @Test
    void rejectsBadPrices() throws Exception {
        for (var price : List.of("0", "-5", "1.999")) {
            assertThat(offer(1, "FIRST", price, worker()).statusCode()).isEqualTo(400);
        }
    }

    @Test
    void workersOnlyTouchTheirStall() throws Exception {
        assertThat(offer(2, "FIRST", "10", worker()).statusCode()).isEqualTo(403);
        var other = id(offer(2, "FIRST", "10", admin()).body());
        var change = "{\"price\":1,\"available\":true,\"version\":0}";
        // Ni por la ruta del otro local ni escondiéndolo bajo la propia.
        assertThat(send("PUT", "/api/v1/stalls/2/products/" + other, change, worker()).statusCode()).isEqualTo(403);
        assertThat(send("PUT", "/api/v1/stalls/1/products/" + other, change, worker()).statusCode()).isEqualTo(404);
        assertThat(send("DELETE", "/api/v1/stalls/1/products/" + other, null, worker()).statusCode())
                .isEqualTo(404);
        assertThat(send("GET", "/api/v1/stalls/2/price-history", null, worker()).statusCode()).isEqualTo(403);
    }

    @Test
    void onlyAdministratorsChangeTheCatalog() throws Exception {
        var body = "{\"name\":\"Frutas\"}";
        assertThat(send("POST", "/api/v1/categories", body, null).statusCode()).isEqualTo(401);
        for (var role : List.of("WORKER", "COURIER", "CLIENT")) {
            var token = TestSupport.token(worker, role);
            assertThat(send("POST", "/api/v1/categories", body, token).statusCode()).isEqualTo(403);
            assertThat(send("DELETE", "/api/v1/products/" + product, null, token).statusCode()).isEqualTo(403);
        }
        offer(1, "FIRST", "32", worker());
        assertThat(send("DELETE", "/api/v1/products/" + product, null, admin()).statusCode()).isEqualTo(409);
        assertThat(offer(1, "SECOND", "1", TestSupport.token(5, "CLIENT")).statusCode()).isEqualTo(403);
    }

    @Test
    void priceChangesReachTheHistoryOnceEvenIfItWasDown() throws Exception {
        var path = "/api/v1/stalls/1/products/" + id(offer(1, "FIRST", "32", worker()).body());
        var change = "{\"price\":28.5,\"available\":true,\"version\":0}";
        assertThat(send("PUT", path, change, worker()).statusCode()).isEqualTo(200);
        assertThat(send("PUT", path, change, worker()).statusCode()).isEqualTo(409);
        // Guardar sin cambios no anota nada.
        assertThat(send("PUT", path, change.replace("\"version\":0", "\"version\":1"), worker()).statusCode())
                .isEqualTo(200);

        history.down = true;
        publisher.publish();
        assertThat(history.entries).isEmpty();
        history.down = false;
        publisher.publish();
        publisher.publish();
        assertThat(history.entries).hasSize(2);
        assertThat(send("GET", "/api/v1/stalls/1/price-history", null, worker()).body())
                .contains("\"oldPrice\":32.00", "\"newPrice\":28.50", "\"authorId\":20");
    }

    @Test
    void tellsWhichImagesAreInUse() throws Exception {
        var request = HttpRequest.newBuilder(uri("/internal/images/used"))
                .header("Content-Type", "application/json")
                .header("X-Service-Secret", "service-test")
                .POST(HttpRequest.BodyPublishers.ofString("[\"images/a.webp\",\"images/b.webp\"]"))
                .build();
        assertThat(send(request).body()).isEqualTo("[\"images/a.webp\"]");
        assertThat(send("POST", "/internal/images/used", "[]", admin()).statusCode()).isEqualTo(403);
    }

    @Test
    void givesCurrentPricesToOtherServicesOnly() throws Exception {
        var offer = id(offer(1, "FIRST", "32", worker()).body());
        var request = HttpRequest.newBuilder(uri("/internal/offers"))
                .header("Content-Type", "application/json")
                .header("X-Service-Secret", "service-test")
                .POST(HttpRequest.BodyPublishers.ofString("[" + offer + ",999999]"))
                .build();
        assertThat(send(request).body()).contains("\"stallId\":1", "\"price\":32.00").doesNotContain("999999");
        assertThat(send("POST", "/internal/offers", "[1]", admin()).statusCode()).isEqualTo(403);
    }

    private HttpResponse<String> offer(long stall, String quality, String price, String token) throws Exception {
        var body = """
                {"productId":%d,"quality":"%s","price":%s}""".formatted(product, quality, price);
        return send("POST", "/api/v1/stalls/" + stall + "/products", body, token);
    }

    private static String admin() {
        return TestSupport.token(1, "ADMIN");
    }

    private static String worker() {
        return TestSupport.token(worker, "WORKER");
    }

    private static long id(String json) {
        var match = Pattern.compile("\"id\":([0-9]+)").matcher(json);
        assertThat(match.find()).as(json).isTrue();
        return Long.parseLong(match.group(1));
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
        var request = HttpRequest.newBuilder(uri(path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return send(request.build());
    }

    private static HttpResponse<String> send(HttpRequest request) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
}
