package com.app.orderservice.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {

    // Lo de cada local en pedidos ya pagados y entregados que aún no se le deposita.
    private static final String owed = """
            SELECT s.stall_id, SUM((SELECT SUM(ROUND(i.unit_price * i.quantity, 2)) FROM order_items i
                    WHERE i.stall_order_id = s.id)
                - CASE WHEN o.discount_stall_id = s.stall_id THEN o.discount ELSE 0 END) AS amount
            FROM stall_orders s JOIN orders o ON o.id = s.order_id
            WHERE o.payment_method = 'TRANSFER' AND o.paid_at IS NOT NULL AND o.status = 'DELIVERED'
                AND s.status <> 'REJECTED' AND s.settled_at IS NULL""";

    private final JdbcClient jdbc;

    PaymentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return la cuenta de cobro, si está configurada. */
    public Optional<Account> account() {
        return jdbc.sql("SELECT clabe, bank, holder FROM payment_account WHERE id = 1").query(Account.class)
                .optional();
    }

    /** @param account CLABE, banco y titular. */
    public void saveAccount(Account account) {
        jdbc.sql("""
                INSERT INTO payment_account (id, clabe, bank, holder) VALUES (1, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET clabe = EXCLUDED.clabe, bank = EXCLUDED.bank,
                    holder = EXCLUDED.holder""")
                .params(account.clabe(), account.bank(), account.holder()).update();
    }

    /**
     * @param orderId pedido que el cliente dice haber pagado.
     * @param at cuándo.
     */
    public void report(long orderId, Instant at) {
        jdbc.sql("UPDATE orders SET payment_reported_at = ?, version = version + 1 WHERE id = ?")
                .params(Timestamp.from(at), orderId).update();
    }

    /**
     * @param orderId pedido pagado.
     * @param administratorId quién confirmó.
     * @param at cuándo.
     */
    public void confirm(long orderId, long administratorId, Instant at) {
        jdbc.sql("""
                UPDATE orders SET paid_at = ?, paid_by = ?, paid_amount = total, version = version + 1
                WHERE id = ?""")
                .params(Timestamp.from(at), administratorId, orderId).update();
    }

    /**
     * Cancela los pedidos por transferencia que nadie dijo haber pagado.
     * @param before fecha límite de creación.
     * @return los pedidos cancelados por no pagarse.
     */
    public List<Expired> expire(Instant before) {
        return jdbc.sql("""
                UPDATE orders SET status = 'CANCELLED', cancel_reason = 'No se recibió el pago a tiempo.',
                    version = version + 1
                WHERE payment_method = 'TRANSFER' AND status = 'PLACED' AND paid_at IS NULL
                    AND payment_reported_at IS NULL AND created_at < ?
                RETURNING id, client_id, discount_stall_id""")
                .param(Timestamp.from(before))
                .query((row, number) -> new Expired(row.getLong("id"), row.getLong("client_id"),
                        row.getObject("discount_stall_id", Long.class) != null))
                .list();
    }

    /**
     * @param month mes (aaaa-mm).
     * @return por local: lo que se le debe, su cuota y si pagó ese mes.
     */
    public List<Stall> stalls(String month) {
        return jdbc.sql("""
                WITH owed AS (%s GROUP BY s.stall_id),
                ids AS (SELECT stall_id FROM owed UNION SELECT stall_id FROM stall_fees
                    UNION SELECT stall_id FROM fee_payments)
                SELECT ids.stall_id, COALESCE(owed.amount, 0) AS owed, COALESCE(f.monthly_fee, 200) AS monthly_fee,
                    p.stall_id IS NOT NULL AS fee_paid
                FROM ids LEFT JOIN owed ON owed.stall_id = ids.stall_id
                    LEFT JOIN stall_fees f ON f.stall_id = ids.stall_id
                    LEFT JOIN fee_payments p ON p.stall_id = ids.stall_id AND p.month = ?
                ORDER BY ids.stall_id""".formatted(owed))
                .param(month).query(Stall.class).list();
    }

    /**
     * @param stallId local.
     * @return cuánto se le debe.
     */
    public BigDecimal owedTo(long stallId) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM (" + owed + " AND s.stall_id = ? GROUP BY s.stall_id) t")
                .param(stallId).query(BigDecimal.class).single();
    }

    /**
     * Marca como depositado lo de un local.
     * @param stallId local.
     * @param at cuándo.
     */
    public void settle(long stallId, Instant at) {
        jdbc.sql("""
                UPDATE stall_orders s SET settled_at = ? FROM orders o
                WHERE o.id = s.order_id AND s.stall_id = ? AND o.payment_method = 'TRANSFER'
                    AND o.paid_at IS NOT NULL AND o.status = 'DELIVERED' AND s.status <> 'REJECTED'
                    AND s.settled_at IS NULL""")
                .params(Timestamp.from(at), stallId).update();
    }

    /**
     * Si el pedido se pagó por transferencia, el repartidor no cobró el envío en efectivo.
     * @return lo que se debe de envíos a cada repartidor (pedidos por transferencia).
     */
    public List<Courier> couriers() {
        return jdbc.sql("""
                SELECT courier_id, SUM(delivery_fee) AS owed FROM orders
                WHERE payment_method = 'TRANSFER' AND status = 'DELIVERED' AND courier_settled_at IS NULL
                GROUP BY courier_id ORDER BY courier_id""")
                .query(Courier.class).list();
    }

    /**
     * @param courierId repartidor.
     * @return cuánto se le debe.
     */
    public BigDecimal owedToCourier(long courierId) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(delivery_fee), 0) FROM orders
                WHERE payment_method = 'TRANSFER' AND status = 'DELIVERED' AND courier_settled_at IS NULL
                    AND courier_id = ?""")
                .param(courierId).query(BigDecimal.class).single();
    }

    /**
     * @param courierId repartidor al que se le depositó.
     * @param at cuándo.
     */
    public void settleCourier(long courierId, Instant at) {
        jdbc.sql("""
                UPDATE orders SET courier_settled_at = ?
                WHERE payment_method = 'TRANSFER' AND status = 'DELIVERED' AND courier_settled_at IS NULL
                    AND courier_id = ?""")
                .params(Timestamp.from(at), courierId).update();
    }

    /**
     * @param stallId local.
     * @param fee cuota mensual.
     */
    public void setFee(long stallId, BigDecimal fee) {
        jdbc.sql("""
                INSERT INTO stall_fees (stall_id, monthly_fee) VALUES (?, ?)
                ON CONFLICT (stall_id) DO UPDATE SET monthly_fee = EXCLUDED.monthly_fee""")
                .params(stallId, fee).update();
    }

    /**
     * @param stallId local.
     * @param month mes pagado.
     * @param administratorId quién lo anotó.
     */
    public void payFee(long stallId, String month, long administratorId) {
        jdbc.sql("""
                INSERT INTO fee_payments (stall_id, month, amount, paid_by)
                VALUES (?, ?, COALESCE((SELECT monthly_fee FROM stall_fees WHERE stall_id = ?), 200), ?)
                ON CONFLICT (stall_id, month) DO NOTHING""")
                .params(stallId, month, stallId, administratorId).update();
    }

    public record Account(String clabe, String bank, String holder) {
    }

    public record Expired(long orderId, long clientId, boolean redeemed) {
    }

    public record Courier(long courierId, BigDecimal owed) {
    }

    public record Stall(long stallId, BigDecimal owed, BigDecimal monthlyFee, boolean feePaid) {
    }
}
