package com.app.orderservice.repository;

import com.app.orderservice.dto.CourierViews;
import com.app.orderservice.model.Assignment;
import com.app.orderservice.model.OrderStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CourierRepository {

    private final JdbcClient jdbc;

    CourierRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param marketIds mercados del repartidor.
     * @return hasta 20 pedidos listos y sin repartidor.
     */
    public List<CourierViews.Available> available(List<Long> marketIds) {
        if (marketIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT o.id, o.market_id, o.delivery_fee, o.created_at,
                    (SELECT count(*) FROM stall_orders s WHERE s.order_id = o.id AND s.status <> 'REJECTED') AS stalls
                FROM orders o
                WHERE o.status = 'READY' AND o.courier_id IS NULL AND o.market_id IN (:markets)
                ORDER BY o.id LIMIT 20""")
                .param("markets", marketIds)
                .query((row, number) -> new CourierViews.Available(row.getLong("id"), row.getLong("market_id"),
                        row.getBigDecimal("delivery_fee"), row.getInt("stalls"),
                        row.getTimestamp("created_at").toInstant()))
                .list();
    }

    /**
     * @param orderId pedido.
     * @return sus datos de entrega, si existe.
     */
    public Optional<Assignment> find(long orderId) {
        return jdbc.sql("SELECT * FROM orders WHERE id = ?").param(orderId).query(this::assignment).optional();
    }

    /**
     * @param orderId pedido que se bloquea hasta terminar la transacción.
     * @return sus datos, si existe.
     */
    public Optional<Assignment> lock(long orderId) {
        return jdbc.sql("SELECT * FROM orders WHERE id = ? FOR UPDATE")
                .param(orderId).query(this::assignment).optional();
    }

    /**
     * @param courierId repartidor.
     * @return el pedido que lleva, si tiene.
     */
    public Optional<Long> activeOrder(long courierId) {
        return jdbc.sql("SELECT id FROM orders WHERE courier_id = ? AND status IN ('READY', 'PICKED_UP')")
                .param(courierId).query(Long.class).optional();
    }

    /**
     * @param orderId pedido.
     * @param courierId repartidor, o null para dejarlo libre.
     */
    public void assign(long orderId, Long courierId) {
        jdbc.sql("UPDATE orders SET courier_id = ?, version = version + 1 WHERE id = ?")
                .params(courierId, orderId).update();
    }

    /**
     * @param orderId pedido.
     * @param status estado nuevo.
     */
    public void setStatus(long orderId, OrderStatus status) {
        jdbc.sql("UPDATE orders SET status = ?, version = version + 1 WHERE id = ?")
                .params(status.name(), orderId).update();
    }

    /**
     * @param orderId pedido.
     * @param attempts códigos fallidos.
     * @param blockedUntil hasta cuándo se bloquea, o null.
     */
    public void setCodeAttempts(long orderId, int attempts, Instant blockedUntil) {
        jdbc.sql("UPDATE orders SET code_attempts = ?, code_blocked_until = ? WHERE id = ?")
                .params(attempts, blockedUntil == null ? null : Timestamp.from(blockedUntil), orderId).update();
    }

    /**
     * @param row fila.
     * @param number posición.
     * @return los datos de entrega.
     */
    private Assignment assignment(ResultSet row, int number) throws SQLException {
        var blocked = row.getTimestamp("code_blocked_until");
        return new Assignment(row.getLong("id"), row.getLong("client_id"), row.getObject("courier_id", Long.class),
                OrderStatus.valueOf(row.getString("status")), row.getLong("market_id"),
                row.getBoolean("decision_pending"), row.getString("delivery_code"), row.getInt("code_attempts"),
                blocked == null ? null : blocked.toInstant());
    }
}
