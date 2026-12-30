package com.app.marketservice;

import com.app.marketservice.event.AuditOutbox;
import com.app.marketservice.event.UserChangeListener;
import org.springframework.data.redis.RedisConnectionFailureException;
import static org.assertj.core.api.Assertions.assertThat;

import com.app.marketservice.security.SessionRegistry;
import com.app.marketservice.service.UserDirectory;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
        "JWT_ISSUER=test-issuer", "JWT_AUDIENCE=test-audience", "SERVICE_CLIENT_SECRET=service-test",
        "spring.rabbitmq.listener.simple.auto-startup=false", "app.audit-delay=PT1H"})
@Import(MarketFlowTest.Fakes.class)
class MarketFlowTest {

    private static final long worker = 20;
    private static final long otherWorker = 21;
    private static final EmbeddedPostgres postgres = start();
    private static final RSAKey key = key();
    private static final HttpServer keys = publishKeys();
    static final Set<String> closed = ConcurrentHashMap.newKeySet();
    static boolean redisDown;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        SessionRegistry testSessions() {
            return token -> {
                if (redisDown) {
                    throw new RedisConnectionFailureException("caído");
                }
                return !closed.contains(token.getClaimAsString("sessionId"));
            };
        }

        @Bean
        @Primary
        UserDirectory testUsers() {
            return userId -> userId == worker || userId == otherWorker;
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("DB_USERNAME", () -> "postgres");
        registry.add("DB_PASSWORD", () -> "postgres");
        registry.add("AUTH_URL", () -> "http://localhost:" + keys.getAddress().getPort());
    }

    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private AuditOutbox auditOutbox;
    @Autowired
    private UserChangeListener userChanges;
    @Value("${local.server.port}")
    private int port;

    @BeforeEach
    void clean() {
        closed.clear();
        for (var table : List.of("stall_members", "stalls", "markets", "zones")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
    }

    @Test
    void anyoneReadsButOnlyAdministratorsWrite() throws Exception {
        var market = createMarket();
        assertThat(send("GET", "/api/v1/zones", null, null).body()).contains("Centro", "\"deliveryFee\":25");
        assertThat(send("GET", "/api/v1/markets/" + market, null, null).statusCode()).isEqualTo(200);
        var zone = "{\"name\":\"Norte\",\"deliveryFee\":30}";
        assertThat(send("POST", "/api/v1/zones", zone, null).statusCode()).isEqualTo(401);
        for (var role : List.of("WORKER", "COURIER", "CLIENT")) {
            assertThat(send("POST", "/api/v1/zones", zone, token(worker, role)).statusCode()).isEqualTo(403);
            assertThat(send("DELETE", "/api/v1/markets/" + market, null, token(worker, role)).statusCode())
                    .isEqualTo(403);
        }
        assertThat(send("GET", "/anything", null, admin()).statusCode()).isEqualTo(403);
    }

    @Test
    void rejectsBadTokens() throws Exception {
        var zone = "{\"name\":\"Norte\",\"deliveryFee\":30}";
        var expired = token(1, "ADMIN", "test-audience", Instant.now().minusSeconds(5), "a");
        var elsewhere = token(1, "ADMIN", "other-audience", Instant.now().plusSeconds(60), "b");
        var closedSession = token(1, "ADMIN", "test-audience", Instant.now().plusSeconds(60), "c");
        closed.add("c");
        for (var token : List.of(expired, elsewhere, closedSession, admin() + "x")) {
            assertThat(send("POST", "/api/v1/zones", zone, token).statusCode()).isEqualTo(401);
        }
    }

    @Test
    void validatesAndReportsConflicts() throws Exception {
        var market = createMarket();
        var negative = "{\"name\":\"Sur\",\"deliveryFee\":-1}";
        assertThat(send("POST", "/api/v1/zones", negative, admin()).statusCode()).isEqualTo(400);
        var repeated = "{\"name\":\"Centro\",\"deliveryFee\":1}";
        assertThat(send("POST", "/api/v1/zones", repeated, admin()).statusCode()).isEqualTo(409);
        var zoneId = jdbc.sql("SELECT id FROM zones").query(Long.class).single();
        assertThat(send("DELETE", "/api/v1/zones/" + zoneId, null, admin()).statusCode()).isEqualTo(409);
        createStall(market, "1");
        assertThat(send("DELETE", "/api/v1/markets/" + market, null, admin()).statusCode()).isEqualTo(409);
        assertThat(send("POST", "/api/v1/stalls", stall(market, "1", null), admin()).statusCode()).isEqualTo(409);
    }

    @Test
    void aSecondSaveWithAnOldVersionIsRejected() throws Exception {
        var market = createMarket();
        var id = createStall(market, "1");
        var path = "/api/v1/stalls/" + id;
        assertThat(send("PUT", path, stall(market, "2", 0L), admin()).statusCode()).isEqualTo(200);
        assertThat(send("PUT", path, stall(market, "3", 0L), admin()).statusCode()).isEqualTo(409);
    }

    @Test
    void aWorkerOnlyTouchesTheirStall() throws Exception {
        var market = createMarket();
        var mine = createStall(market, "1");
        var other = createStall(market, "2");
        assertThat(addMember(mine, worker).statusCode()).isEqualTo(204);
        assertThat(addMember(other, otherWorker).statusCode()).isEqualTo(204);

        var token = token(worker, "WORKER");
        var open = "{\"open\":true}";
        assertThat(send("PUT", "/api/v1/stalls/" + mine + "/open", open, token).statusCode()).isEqualTo(204);
        assertThat(send("PUT", "/api/v1/stalls/" + other + "/open", open, token).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/api/v1/stalls/mine", null, token).body()).contains("\"id\":" + mine,
                "\"open\":true");
        assertThat(send("GET", "/api/v1/stalls/" + mine + "/members", null, token).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/api/v1/stalls/" + mine + "/members", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void onlyFreeWorkersCanBeAssigned() throws Exception {
        var market = createMarket();
        var first = createStall(market, "1");
        var second = createStall(market, "2");
        assertThat(addMember(first, 99).statusCode()).isEqualTo(400);
        assertThat(addMember(first, worker).statusCode()).isEqualTo(204);
        assertThat(addMember(second, worker).statusCode()).isEqualTo(409);
        var member = "/api/v1/stalls/" + first + "/members/" + worker;
        assertThat(send("DELETE", member, null, admin()).statusCode()).isEqualTo(204);
        assertThat(addMember(second, worker).statusCode()).isEqualTo(204);
    }

    @Test
    void theInternalQueryNeedsTheServiceSecret() throws Exception {
        var id = createStall(createMarket(), "1");
        addMember(id, worker);
        var path = "/internal/members/" + worker;
        assertThat(send("GET", path, null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", path, null, admin()).statusCode()).isEqualTo(403);
        var request = HttpRequest.newBuilder(uri(path)).header("X-Service-Secret", "service-test").build();
        assertThat(send(request).body()).isEqualTo("{\"stallId\":" + id + "}");
    }

    @Test
    void answersOtherServicesAboutStallsAndImages() throws Exception {
        var market = createMarket();
        var id = createStall(market, "1");
        jdbc.sql("UPDATE stalls SET image_url = 'http://cdn.test/images/a.webp'").update();
        var stalls = HttpRequest.newBuilder(uri("/internal/markets/" + market + "/stalls"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(stalls).body()).isEqualTo("[" + id + "]");
        var images = HttpRequest.newBuilder(uri("/internal/images/used"))
                .header("Content-Type", "application/json")
                .header("X-Service-Secret", "service-test")
                .POST(HttpRequest.BodyPublishers.ofString("[\"images/a.webp\",\"images/b.webp\"]"))
                .build();
        assertThat(send(images).body()).isEqualTo("[\"images/a.webp\"]");
        assertThat(send("POST", "/internal/images/used", "[]", admin()).statusCode()).isEqualTo(403);
    }

    @Test
    void keepsPresentationPhotosAndProtectsThemFromCleanup() throws Exception {
        var market = createMarket();
        var zone = jdbc.sql("SELECT zone_id FROM markets WHERE id = ?").param(market).query(Long.class).single();
        var photo = "\"http://cdn.test/images/c.webp\"";
        var body = "{\"zoneId\":" + zone + ",\"name\":\"Jamaica\",\"address\":\"Calle 1\"%s}";
        var path = "/api/v1/markets/" + market;

        var tooMany = String.join(",", java.util.Collections.nCopies(6, photo));
        assertThat(send("PUT", path, body.formatted(",\"photos\":[" + tooMany + "]"), admin()).statusCode())
                .isEqualTo(400);
        assertThat(send("PUT", path, body.formatted(",\"photos\":[" + photo + "]"), admin()).statusCode())
                .isEqualTo(204);
        // Guardar sin la lista no borra las fotos.
        assertThat(send("PUT", path, body.formatted(""), admin()).statusCode()).isEqualTo(204);
        assertThat(send("GET", path, null, null).body()).contains("\"photos\":[" + photo + "]");

        var stall = "{\"marketId\":" + market + ",\"name\":\"Don Beto\",\"number\":\"9\","
                + "\"imageUrl2\":\"http://cdn.test/images/d.webp\"}";
        assertThat(send("POST", "/api/v1/stalls", stall, admin()).statusCode()).isEqualTo(201);
        var images = HttpRequest.newBuilder(uri("/internal/images/used"))
                .header("Content-Type", "application/json")
                .header("X-Service-Secret", "service-test")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "[\"images/c.webp\",\"images/d.webp\",\"images/e.webp\"]"))
                .build();
        assertThat(send(images).body()).isEqualTo("[\"images/c.webp\",\"images/d.webp\"]");
    }

    @Test
    void tellsOrdersTheFeeAndWhichStallsAreOpen() throws Exception {
        var market = createMarket();
        var id = createStall(market, "1");
        var request = HttpRequest.newBuilder(uri("/internal/markets/" + market + "/ordering"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(request).body()).contains("\"deliveryFee\":25", "\"id\":" + id, "\"open\":false");
    }

    @Test
    void describesMarketsForCouriers() throws Exception {
        var market = createMarket();
        var stall = createStall(market, "7");
        var request = HttpRequest.newBuilder(uri("/internal/markets/" + market + "/summary"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(request).body()).contains("\"id\":" + stall, "\"number\":\"7\"", "\"address\"");
        var missing = HttpRequest.newBuilder(uri("/internal/zones/999999/markets"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(missing).statusCode()).isEqualTo(404);
    }

    @Test
    void writesDownChangesAndKeepsThemWhileTheQueueIsDown() throws Exception {
        var market = createMarket();
        var stall = createStall(market, "31");
        var saved = jdbc.sql("SELECT payload::text FROM audit_outbox WHERE routing_key = 'audit.stall.created'"
                + " ORDER BY created_at DESC LIMIT 1").query(String.class).single();
        assertThat(saved).contains("\"authorRole\": \"ADMIN\"", "\"entityId\": " + stall, "\"number\": \"31\"");

        auditOutbox.publish();
        assertThat(jdbc.sql("SELECT count(*) FROM audit_outbox WHERE published_at IS NOT NULL")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void releasesTheStallOfSomeoneWhoStopsBeingAWorker() throws Exception {
        var stall = createStall(createMarket(), "32");
        jdbc.sql("INSERT INTO stall_members (stall_id, user_id) VALUES (?, 777)").param(Long.parseLong(stall + ""))
                .update();
        var members = jdbc.sql("SELECT count(*) FROM stall_members WHERE user_id = 777").query(Integer.class);
        userChanges.apply("{\"action\":\"ROLE_CHANGED\",\"entityId\":777,\"newValue\":{\"role\":\"WORKER\"}}");
        assertThat(members.single()).isEqualTo(1);
        userChanges.apply("{\"action\":\"DELETED\",\"entityId\":777}");
        assertThat(members.single()).isZero();
    }

    @Test
    void deniesAccessWhenRedisIsDown() throws Exception {
        redisDown = true;
        try {
            var request = HttpRequest.newBuilder(uri("/api/v1/stalls/mine"))
                    .header("Authorization", "Bearer " + token(worker, "WORKER")).build();
            assertThat(send(request).statusCode()).isEqualTo(503);
        } finally {
            redisDown = false;
        }
    }

    @Test
    void aNewStallIsHiddenFromClientsUntilItIsAuthorized() throws Exception {
        var market = createMarket();
        var stall = createStall(market, "1");
        var list = "/api/v1/stalls?marketId=" + market;
        assertThat(send("GET", list, null, null).body()).isEqualTo("[]");
        assertThat(send("GET", list, null, admin()).body()).contains("\"authorized\":false");

        var authorization = "/api/v1/stalls/" + stall + "/authorization";
        assertThat(send("PUT", authorization, null, token(2, "WORKER")).statusCode()).isEqualTo(403);
        assertThat(send("PUT", authorization, null, admin()).statusCode()).isEqualTo(204);
        assertThat(send("GET", list, null, null).body()).contains("\"authorized\":true");
    }

    private long createMarket() throws Exception {
        var zone = send("POST", "/api/v1/zones", "{\"name\":\"Centro\",\"deliveryFee\":25}", admin());
        assertThat(zone.statusCode()).isEqualTo(201);
        var body = """
                {"zoneId":%d,"name":"Jamaica","address":"Calle 1"}""".formatted(id(zone.body()));
        return id(send("POST", "/api/v1/markets", body, admin()).body());
    }

    private static String stall(long market, String number, Long version) {
        return """
                {"marketId":%d,"name":"Don Beto","number":"%s","version":%s}""".formatted(market, number, version);
    }

    private long createStall(long market, String number) throws Exception {
        var response = send("POST", "/api/v1/stalls", stall(market, number, null), admin());
        assertThat(response.statusCode()).isEqualTo(201);
        return id(response.body());
    }

    private HttpResponse<String> addMember(long stall, long user) throws Exception {
        return send("POST", "/api/v1/stalls/" + stall + "/members", "{\"userId\":" + user + "}", admin());
    }

    private static long id(String json) {
        var match = Pattern.compile("\"id\":([0-9]+)").matcher(json);
        assertThat(match.find()).isTrue();
        return Long.parseLong(match.group(1));
    }

    private static String admin() {
        return token(1, "ADMIN");
    }

    private static String token(long userId, String role) {
        return token(userId, role, "test-audience", Instant.now().plusSeconds(60), "session-" + userId);
    }

    private static String token(long userId, String role, String audience, Instant expires, String session) {
        var claims = new JWTClaimsSet.Builder()
                .issuer("test-issuer").audience(audience).subject(String.valueOf(userId))
                .expirationTime(Date.from(expires))
                .claim("roles", List.of(role)).claim("sessionId", session).claim("accountVersion", 1)
                .build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims);
        try {
            token.sign(new RSASSASigner(key));
        } catch (com.nimbusds.jose.JOSEException failure) {
            throw new IllegalStateException(failure);
        }
        return token.serialize();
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

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException failure) {
            throw new IllegalStateException("No se pudo arrancar PostgreSQL de prueba", failure);
        }
    }

    private static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048).keyID("test").generate();
        } catch (com.nimbusds.jose.JOSEException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static HttpServer publishKeys() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            var body = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/.well-known/jwks.json", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
