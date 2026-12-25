package com.app.rewardservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.rewardservice.event.OrderEvent;
import com.app.rewardservice.security.SessionRegistry;
import com.app.rewardservice.service.PointsService;
import com.app.rewardservice.service.StallDirectory;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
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
        "MARKET_URL=http://localhost:1", "spring.rabbitmq.listener.simple.auto-startup=false"})
@Import(RewardFlowTest.Fakes.class)
class RewardFlowTest {

    private static final long client = 30;
    private static final long worker = 20;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        SessionRegistry testSessions() {
            return token -> true;
        }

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
                    return stallId < 100;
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
    private PointsService points;
    @Value("${local.server.port}")
    private int port;

    @BeforeEach
    void clean() {
        for (var table : List.of("reward_movements", "reward_accounts", "rewards", "reward_programs",
                "processed_events", "cancelled_orders")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
    }

    @Test
    void eachStallManagesOnlyItsOwnRules() throws Exception {
        var workerToken = TestSupport.token(worker, "WORKER");
        var rule = "{\"pesosPerPoint\":10,\"active\":true}";
        var reward = "{\"name\":\"Descuento\",\"pointsCost\":5,\"discount\":20}";
        assertThat(send("POST", "/api/v1/stalls/1/rewards", reward, workerToken).statusCode()).isEqualTo(409);
        assertThat(send("PUT", "/api/v1/stalls/1/reward-program", rule, workerToken).statusCode()).isEqualTo(200);
        assertThat(send("POST", "/api/v1/stalls/1/rewards", reward, workerToken).statusCode()).isEqualTo(201);
        assertThat(send("GET", "/api/v1/stalls/1/reward-program", null, null).body()).contains("Descuento");

        assertThat(send("PUT", "/api/v1/stalls/2/reward-program", rule, workerToken).statusCode()).isEqualTo(403);
        assertThat(send("PUT", "/api/v1/stalls/1/reward-program", rule, TestSupport.token(client, "CLIENT"))
                .statusCode()).isEqualTo(403);
        assertThat(send("PUT", "/api/v1/stalls/500/reward-program", rule, TestSupport.token(1, "ADMIN"))
                .statusCode()).isEqualTo(404);
        assertThat(send("GET", "/api/v1/rewards/balances", null, workerToken).statusCode()).isEqualTo(403);
        assertThat(send("POST", "/internal/redemptions", "{}", TestSupport.token(1, "ADMIN")).statusCode())
                .isEqualTo(403);
    }

    @Test
    void addsPointsOnceAndRoundsDown() throws Exception {
        program(1, "10");
        var event = delivered(100, "99.90");
        points.apply(event);
        points.apply(event);
        points.apply(delivered(100, "99.90"));
        assertThat(send("GET", "/api/v1/rewards/balances", null, TestSupport.token(client, "CLIENT")).body())
                .isEqualTo("[{\"stallId\":1,\"balance\":9}]");
    }

    @Test
    void redeemsWithoutGoingBelowZeroAndReturnsOnce() throws Exception {
        var reward = program(1, "10");
        points.apply(delivered(100, "80"));
        assertThat(redeem(200, reward, "12").body()).contains("\"discount\":12");
        assertThat(redeem(201, reward, "50").body()).contains("No te alcanzan");

        var cancel = cancelled(200);
        points.apply(cancel);
        points.apply(cancel);
        points.apply(cancelled(200));
        assertThat(balance()).isEqualTo(8);
        assertThat(redeem(200, reward, "50").statusCode()).isEqualTo(409);

        points.apply(cancelled(300));
        assertThat(redeem(300, reward, "50").statusCode()).isEqualTo(409);
        assertThat(balance()).isEqualTo(8);
    }

    @Test
    void twoRedemptionsAtOnceSpendTheBalanceOnlyOnce() throws Exception {
        var reward = program(1, "10");
        points.apply(delivered(100, "50"));
        var codes = new ArrayList<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> redeem(201, reward, "50").statusCode());
            var second = pool.submit(() -> redeem(202, reward, "50").statusCode());
            codes.add(first.get());
            codes.add(second.get());
        }
        assertThat(codes).containsExactlyInAnyOrder(200, 409);
        assertThat(balance()).isZero();
    }

    private long program(long stall, String pesos) {
        jdbc.sql("INSERT INTO reward_programs (stall_id, pesos_per_point) VALUES (?, ?)")
                .params(stall, new BigDecimal(pesos)).update();
        return jdbc.sql("""
                INSERT INTO rewards (stall_id, name, points_cost, discount) VALUES (?, 'Premio', 5, 20) RETURNING id""")
                .param(stall).query(Long.class).single();
    }

    private static OrderEvent delivered(long order, String amount) {
        return new OrderEvent(UUID.randomUUID(), OrderEvent.Type.DELIVERED, order, client,
                List.of(new OrderEvent.StallAmount(1, new BigDecimal(amount))));
    }

    private static OrderEvent cancelled(long order) {
        return new OrderEvent(UUID.randomUUID(), OrderEvent.Type.REDEMPTION_CANCELLED, order, client, List.of());
    }

    private int balance() {
        return jdbc.sql("SELECT balance FROM reward_accounts WHERE client_id = ?")
                .param(client).query(Integer.class).single();
    }

    private HttpResponse<String> redeem(long order, long reward, String amount) throws Exception {
        var body = """
                {"orderId":%d,"clientId":%d,"rewardId":%d,"stalls":[{"stallId":1,"amount":%s}]}"""
                .formatted(order, client, reward, amount);
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/internal/redemptions"))
                .header("X-Service-Secret", "service-test")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try (var http = HttpClient.newHttpClient()) {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        }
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
