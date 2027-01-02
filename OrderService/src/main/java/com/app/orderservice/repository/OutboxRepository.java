package com.app.orderservice.repository;

import com.app.orderservice.event.OrderEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class OutboxRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    OutboxRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record Pending(UUID eventId, String type, String payload) {
    }

    /**
     * Guarda un aviso pendiente en la misma transacción que cambia el pedido.
     * Se llama dentro de la misma transacción que cambia el pedido.
     * @param type tipo de aviso.
     * @param orderId pedido.
     * @param clientId cliente.
     * @param stalls cuánto se pagó en cada local.
     */
    public void add(OrderEvent.Type type, long orderId, long clientId, List<OrderEvent.StallAmount> stalls) {
        var event = new OrderEvent(UUID.randomUUID(), type, orderId, clientId, stalls);
        jdbc.sql("INSERT INTO outbox_events (event_id, event_type, version, payload) VALUES (?, ?, 1, ?::jsonb)")
                .params(event.eventId(), type.name(), json.writeValueAsString(event))
                .update();
    }

    /** @return hasta 100 avisos sin enviar. */
    public List<Pending> pending() {
        return jdbc.sql("""
                SELECT event_id, event_type, payload::text AS payload FROM outbox_events
                WHERE published_at IS NULL ORDER BY occurred_at LIMIT 100""")
                .query((row, number) -> new Pending(row.getObject("event_id", UUID.class),
                        row.getString("event_type"), row.getString("payload")))
                .list();
    }

    /** @param eventId aviso ya enviado. */
    public void published(UUID eventId) {
        jdbc.sql("UPDATE outbox_events SET published_at = now() WHERE event_id = ?").param(eventId).update();
    }
}
