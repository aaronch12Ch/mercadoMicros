package com.app.apigateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.apigateway.security.RequestCounter;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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
        "GATEWAY_SECRET=gateway-test", "REQUESTS_PER_MINUTE=3", "CORS_ORIGINS=http://web.example.test"})
@Import(ApiGatewayApplicationTest.FakeCounter.class)
class ApiGatewayApplicationTest {

    static final Map<String, Long> counts = new ConcurrentHashMap<>();
    static volatile Headers received;
    static final HttpServer auth = startAuth();

    @TestConfiguration
    static class FakeCounter {

        @Bean
        @Primary
        RequestCounter counter() {
            return address -> counts.merge(address, 1L, Long::sum);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("AUTH_URL", () -> "http://localhost:" + auth.getAddress().getPort());
        registry.add("MARKET_URL", () -> "http://localhost:" + auth.getAddress().getPort());
    }

    @Value("${local.server.port}")
    private int port;

    @BeforeEach
    void clear() {
        counts.clear();
        received = null;
    }

    @Test
    void forwardsWithItsOwnHeaders() throws Exception {
        var request = request("/api/v1/auth/login")
                .header("X-Client-Ip", "9.9.9.9")
                .header("X-Gateway-Secret", "forged")
                .build();
        assertThat(send(request).statusCode()).isEqualTo(200);
        assertThat(received.get("X-Gateway-Secret")).containsExactly("gateway-test");
        assertThat(received.get("X-Client-Ip")).hasSize(1).doesNotContain("9.9.9.9");
    }

    @Test
    void forwardsUserRoutes() throws Exception {
        assertThat(send(request("/api/v1/users").build()).statusCode()).isEqualTo(200);
        assertThat(send(request("/api/v1/users/5").build()).statusCode()).isEqualTo(200);
    }

    @Test
    void forwardsMarketRoutes() throws Exception {
        assertThat(send(request("/api/v1/zones").build()).statusCode()).isEqualTo(200);
        assertThat(send(request("/api/v1/stalls/5/members").build()).statusCode()).isEqualTo(200);
    }

    @Test
    void internalRoutesAreNotPublished() throws Exception {
        assertThat(send(request("/internal/mail").build()).statusCode()).isEqualTo(401);
        assertThat(received).isNull();
    }

    @Test
    void limitsRequestsPerAddress() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(send(request("/api/v1/auth/login").build()).statusCode()).isEqualTo(200);
        }
        var blocked = send(request("/api/v1/auth/login").build());
        assertThat(blocked.statusCode()).isEqualTo(429);
        assertThat(blocked.headers().firstValue("Retry-After")).hasValue("60");
    }

    @Test
    void acceptsOnlyTheConfiguredOrigin() throws Exception {
        var allowed = send(request("/api/v1/auth/login").header("Origin", "http://web.example.test").build());
        assertThat(allowed.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://web.example.test");
        var other = send(request("/api/v1/auth/login").header("Origin", "http://other.example.test").build());
        assertThat(other.statusCode()).isEqualTo(403);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private static HttpResponse<Void> send(HttpRequest request) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.discarding());
        }
    }

    private static HttpServer startAuth() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                received = exchange.getRequestHeaders();
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
