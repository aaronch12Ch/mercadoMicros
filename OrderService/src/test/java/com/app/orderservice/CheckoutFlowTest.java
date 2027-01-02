package com.app.orderservice;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CheckoutFlowTest extends OrderTestBase {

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
}
