package com.app.catalogservice.repository;

import com.app.catalogservice.model.Offer;
import com.app.catalogservice.model.PriceChange;
import com.app.catalogservice.model.Quality;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OutboxRepository {

    private final JdbcClient jdbc;

    OutboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Deja pendiente el cambio para el historial.
     * Se llama dentro de la misma transacción que cambia el precio.
     * @param offer oferta con el precio nuevo.
     * @param oldPrice precio anterior, o null.
     * @param authorId quién lo cambió.
     */
    public void priceChanged(Offer offer, BigDecimal oldPrice, long authorId) {
        jdbc.sql("""
                INSERT INTO outbox_events (event_id, event_type, version, payload)
                VALUES (?, 'PRICE_CHANGED', ?, jsonb_build_object('stallId', ?::bigint, 'productId', ?::bigint,
                    'quality', ?::text, 'oldPrice', ?::numeric, 'newPrice', ?::numeric, 'authorId', ?::bigint))""")
                .params(UUID.randomUUID(), offer.version(), offer.stallId(), offer.productId(),
                        offer.quality().name(), oldPrice, offer.price(), authorId)
                .update();
    }

    /** @return hasta 100 cambios sin enviar. */
    public List<PriceChange> pending() {
        return jdbc.sql("""
                SELECT event_id, occurred_at, payload->>'stallId' AS stall, payload->>'productId' AS product,
                    payload->>'quality' AS quality, payload->>'oldPrice' AS old_price,
                    payload->>'newPrice' AS new_price, payload->>'authorId' AS author
                FROM outbox_events WHERE published_at IS NULL ORDER BY occurred_at LIMIT 100""")
                .query((row, number) -> new PriceChange(row.getString("event_id"), row.getLong("stall"),
                        row.getLong("product"), Quality.valueOf(row.getString("quality")),
                        row.getBigDecimal("old_price"), row.getBigDecimal("new_price"), row.getLong("author"),
                        row.getTimestamp("occurred_at").toInstant()))
                .list();
    }

    /** @param eventId cambio ya enviado. */
    public void published(String eventId) {
        jdbc.sql("UPDATE outbox_events SET published_at = now() WHERE event_id = ?")
                .param(UUID.fromString(eventId)).update();
    }
}
