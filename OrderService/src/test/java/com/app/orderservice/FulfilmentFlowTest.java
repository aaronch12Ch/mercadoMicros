package com.app.orderservice;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class FulfilmentFlowTest extends OrderTestBase {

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
}
