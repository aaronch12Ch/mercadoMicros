package com.app.orderservice;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PaymentFlowTest extends OrderTestBase {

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
}
