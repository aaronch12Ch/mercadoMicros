package com.app.orderservice.repository;

import com.app.orderservice.model.Item;
import com.app.orderservice.model.Order;
import com.app.orderservice.model.OrderStatus;
import com.app.orderservice.model.Part;
import com.app.orderservice.model.PartStatus;
import com.app.orderservice.model.PaymentMethod;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {

    private static final int pageSize = 20;

    private final JdbcClient jdbc;

    OrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserta un pedido.
     * @param requestId identificador que evita duplicados.
     * @param clientId cliente.
     * @param marketId mercado.
     * @param address dirección.
     * @param code código de entrega.
     * @param fee costo de envío.
     * @param total total.
     * @param latitude latitud, o null.
     * @param longitude longitud, o null.
     * @param method forma de pago.
     * @return el id del pedido.
     */
    public long create(UUID requestId, long clientId, long marketId, String address, String code,
            BigDecimal fee, BigDecimal total, Double latitude, Double longitude, PaymentMethod method) {
        return jdbc.sql("""
                INSERT INTO orders (request_id, client_id, market_id, delivery_address, delivery_code,
                    delivery_fee, total, delivery_latitude, delivery_longitude, payment_method)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(requestId, clientId, marketId, address, code, fee, total, latitude, longitude, method.name())
                .query(Long.class).single();
    }

    /**
     * @param orderId pedido.
     * @param stallId local.
     * @return el id de la parte de ese local.
     */
    public long createPart(long orderId, long stallId) {
        return jdbc.sql("INSERT INTO stall_orders (order_id, stall_id) VALUES (?, ?) RETURNING id")
                .params(orderId, stallId).query(Long.class).single();
    }

    /**
     * @param partId parte del pedido.
     * @param item producto comprado.
     */
    public void addItem(long partId, Item item) {
        jdbc.sql("""
                INSERT INTO order_items (stall_order_id, stall_product_id, product_name, quality, unit, unit_price,
                    quantity)
                VALUES (?, ?, ?, ?, ?, ?, ?)""")
                .params(partId, item.stallProductId(), item.productName(), item.quality(), item.unit(),
                        item.unitPrice(), item.quantity())
                .update();
    }

    /**
     * @param orderId pedido.
     * @param stallId local del premio, o null.
     * @param discount descuento.
     * @param total total ya descontado.
     */
    public void setDiscount(long orderId, Long stallId, BigDecimal discount, BigDecimal total) {
        jdbc.sql("UPDATE orders SET discount_stall_id = ?, discount = ?, total = ? WHERE id = ?")
                .params(stallId, discount, total, orderId).update();
    }

    /**
     * @param id pedido.
     * @return el pedido, si existe.
     */
    public Optional<Order> find(long id) {
        return jdbc.sql("SELECT * FROM orders WHERE id = ?").param(id).query(this::order).optional();
    }

    /**
     * Bloquea el pedido hasta terminar la transacción: dos cambios de estado no se cruzan.
     * @param id pedido que se bloquea.
     * @return el pedido, si existe.
     */
    public Optional<Order> lock(long id) {
        return jdbc.sql("SELECT * FROM orders WHERE id = ? FOR UPDATE").param(id).query(this::order).optional();
    }

    /**
     * @param requestId identificador de la compra.
     * @return el pedido creado con él, si existe.
     */
    public Optional<Order> findByRequest(UUID requestId) {
        return jdbc.sql("SELECT * FROM orders WHERE request_id = ?").param(requestId).query(this::order).optional();
    }

    /**
     * clientId nulo significa todos, solo para el administrador.
     * @param clientId cliente, o null para todos.
     * @param page número de página.
     * @return 20 pedidos, del más nuevo al más viejo.
     */
    public List<Order> page(Long clientId, int page) {
        return jdbc.sql("""
                SELECT * FROM orders WHERE CAST(:client AS BIGINT) IS NULL OR client_id = :client
                ORDER BY id DESC LIMIT :size OFFSET :offset""")
                .param("client", clientId).param("size", pageSize).param("offset", (long) Math.max(0, page) * pageSize)
                .query(this::order).list();
    }

    /**
     * @param orderId pedido.
     * @return sus partes por local.
     */
    public List<Part> parts(long orderId) {
        return jdbc.sql("SELECT * FROM stall_orders WHERE order_id = ? ORDER BY id")
                .param(orderId).query(Part.class).list();
    }

    /**
     * @param id parte.
     * @return la parte, si existe.
     */
    public Optional<Part> part(long id) {
        return jdbc.sql("SELECT * FROM stall_orders WHERE id = ?").param(id).query(Part.class).optional();
    }

    /**
     * @param stallId local.
     * @param page número de página.
     * @return sus partes; sin las transferencias no pagadas.
     */
    public List<Part> partsOfStall(long stallId, int page) {
        return jdbc.sql("""
                SELECT s.* FROM stall_orders s JOIN orders o ON o.id = s.order_id
                WHERE s.stall_id = ? AND (o.payment_method = 'CASH' OR o.paid_at IS NOT NULL)
                ORDER BY s.id DESC LIMIT ? OFFSET ?""")
                .params(stallId, pageSize, (long) Math.max(0, page) * pageSize).query(Part.class).list();
    }

    /**
     * @param partId parte.
     * @return sus productos.
     */
    public List<Item> items(long partId) {
        return jdbc.sql("""
                SELECT stall_product_id, product_name, quality, unit, unit_price, quantity
                FROM order_items WHERE stall_order_id = ? ORDER BY id""")
                .param(partId).query(Item.class).list();
    }

    /**
     * @param partId parte.
     * @param status estado nuevo.
     * @param reason motivo de rechazo, o null.
     */
    public void setPart(long partId, PartStatus status, String reason) {
        jdbc.sql("UPDATE stall_orders SET status = ?, reject_reason = ? WHERE id = ?")
                .params(status.name(), reason, partId).update();
    }

    /**
     * Cambia el estado de un pedido.
     * @param id pedido.
     * @param status estado.
     * @param decisionPending si el cliente debe decidir.
     * @param total total.
     * @param reason motivo de cancelación, o null.
     */
    public void update(long id, OrderStatus status, boolean decisionPending, BigDecimal total, String reason) {
        jdbc.sql("""
                UPDATE orders SET status = ?, decision_pending = ?, total = ?, cancel_reason = ?,
                    version = version + 1
                WHERE id = ?""")
                .params(status.name(), decisionPending, total, reason, id).update();
    }

    /**
     * @param row fila.
     * @param number posición.
     * @return el pedido.
     */
    private Order order(ResultSet row, int number) throws SQLException {
        return new Order(row.getLong("id"), row.getLong("client_id"), row.getLong("market_id"),
                OrderStatus.valueOf(row.getString("status")), row.getString("delivery_address"),
                row.getString("delivery_code"), row.getBigDecimal("delivery_fee"), row.getBigDecimal("discount"),
                row.getBigDecimal("total"), row.getString("cancel_reason"), row.getBoolean("decision_pending"),
                row.getTimestamp("created_at").toInstant(), row.getObject("discount_stall_id", Long.class),
                row.getObject("delivery_latitude", Double.class), row.getObject("delivery_longitude", Double.class),
                PaymentMethod.valueOf(row.getString("payment_method")), instant(row, "payment_reported_at"),
                instant(row, "paid_at"), row.getBigDecimal("paid_amount"));
    }

    /**
     * @param row fila.
     * @param column columna de fecha.
     * @return la fecha, o null.
     */
    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
