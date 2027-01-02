package com.app.marketservice;

import java.net.http.HttpRequest;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MarketAccessFlowTest extends MarketTestBase {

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
}
