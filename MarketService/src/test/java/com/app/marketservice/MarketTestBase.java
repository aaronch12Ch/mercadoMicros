package com.app.marketservice;

import com.app.marketservice.event.AuditOutbox;
import com.app.marketservice.event.UserChangeListener;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "JWT_ISSUER=test-issuer", "JWT_AUDIENCE=test-audience", "SERVICE_CLIENT_SECRET=service-test",
        "spring.rabbitmq.listener.simple.auto-startup=false", "app.audit-delay=PT1H"})
@Import(MarketTestBase.Fakes.class)
abstract class MarketTestBase {

    static final long worker = 20;

    static final long otherWorker = 21;

    static final EmbeddedPostgres postgres = start();

    static final RSAKey key = key();

    static final HttpServer keys = publishKeys();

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
    JdbcClient jdbc;

    @Autowired
    AuditOutbox auditOutbox;

    @Autowired
    UserChangeListener userChanges;

    @Value("${local.server.port}")
    int port;

    @BeforeEach
    void clean() {
        closed.clear();
        for (var table : List.of("stall_members", "stalls", "markets", "zones")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
    }

    long createMarket() throws Exception {
        var zone = send("POST", "/api/v1/zones", "{\"name\":\"Centro\",\"deliveryFee\":25}", admin());
        assertThat(zone.statusCode()).isEqualTo(201);
        var body = """
                {"zoneId":%d,"name":"Jamaica","address":"Calle 1"}""".formatted(id(zone.body()));
        return id(send("POST", "/api/v1/markets", body, admin()).body());
    }

    static String stall(long market, String number, Long version) {
        return """
                {"marketId":%d,"name":"Don Beto","number":"%s","version":%s}""".formatted(market, number, version);
    }

    long createStall(long market, String number) throws Exception {
        var response = send("POST", "/api/v1/stalls", stall(market, number, null), admin());
        assertThat(response.statusCode()).isEqualTo(201);
        return id(response.body());
    }

    HttpResponse<String> addMember(long stall, long user) throws Exception {
        return send("POST", "/api/v1/stalls/" + stall + "/members", "{\"userId\":" + user + "}", admin());
    }

    static long id(String json) {
        var match = Pattern.compile("\"id\":([0-9]+)").matcher(json);
        assertThat(match.find()).isTrue();
        return Long.parseLong(match.group(1));
    }

    static String admin() {
        return token(1, "ADMIN");
    }

    static String token(long userId, String role) {
        return token(userId, role, "test-audience", Instant.now().plusSeconds(60), "session-" + userId);
    }

    static String token(long userId, String role, String audience, Instant expires, String session) {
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

    URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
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

    static HttpResponse<String> send(HttpRequest request) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException failure) {
            throw new IllegalStateException("No se pudo arrancar PostgreSQL de prueba", failure);
        }
    }

    static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048).keyID("test").generate();
        } catch (com.nimbusds.jose.JOSEException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static HttpServer publishKeys() {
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
