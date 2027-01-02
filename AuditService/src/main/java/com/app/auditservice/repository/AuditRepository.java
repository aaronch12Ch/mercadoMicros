package com.app.auditservice.repository;

import com.app.auditservice.event.ChangeEvent;
import com.app.auditservice.model.Author;
import com.app.auditservice.model.Entry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class AuditRepository {

    private static final int pageSize = 50;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    AuditRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * @param eventId aviso.
     * @return true si ya se escribió.
     */
    public boolean processed(UUID eventId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM processed_events WHERE event_id = ?)")
                .param(eventId).query(Boolean.class).single();
    }

    /**
     * Verdadero solo la primera vez.
     * @param eventId aviso.
     * @return true solo la primera vez.
     */
    public boolean firstTime(UUID eventId) {
        return jdbc.sql("INSERT INTO processed_events (event_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(eventId).update() == 1;
    }

    /**
     * @param event cambio.
     * @param author quién lo hizo.
     */
    public void add(ChangeEvent event, Author author) {
        jdbc.sql("""
                INSERT INTO audit_entries (entity_type, action, entity_id, stall_id, author_id, author_name,
                    author_email, author_role, old_value, new_value, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?)""")
                .params(event.entity(), event.action(), event.entityId(), event.stallId(), event.authorId(),
                        author.name(), author.email(), event.authorRole(), text(event.oldValue()),
                        text(event.newValue()), Timestamp.from(event.occurredAt()))
                .update();
    }

    /**
     * @param entity tipo, o null.
     * @param action acción, o null.
     * @param from desde, o null.
     * @param to hasta, o null.
     * @param page número de página.
     * @return 50 entradas, de la más nueva a la más vieja.
     */
    public List<Entry> find(String entity, String action, Instant from, Instant to, int page) {
        return jdbc.sql("""
                SELECT * FROM audit_entries
                WHERE (CAST(:entity AS text) IS NULL OR entity_type = :entity)
                    AND (CAST(:action AS text) IS NULL OR action = :action)
                    AND (CAST(:from AS timestamptz) IS NULL OR occurred_at >= :from)
                    AND (CAST(:to AS timestamptz) IS NULL OR occurred_at < :to)
                ORDER BY occurred_at DESC, id DESC LIMIT :size OFFSET :offset""")
                .param("entity", entity).param("action", action)
                .param("from", from == null ? null : Timestamp.from(from))
                .param("to", to == null ? null : Timestamp.from(to))
                .param("size", pageSize).param("offset", (long) Math.max(0, page) * pageSize)
                .query(this::entry).list();
    }

    /**
     * @param row fila.
     * @param number posición.
     * @return la entrada.
     */
    private Entry entry(ResultSet row, int number) throws SQLException {
        return new Entry(row.getLong("id"), row.getString("entity_type"), row.getString("action"),
                row.getLong("entity_id"), row.getObject("stall_id", Long.class),
                row.getObject("author_id", Long.class), row.getString("author_name"), row.getString("author_email"),
                row.getString("author_role"), tree(row.getString("old_value")), tree(row.getString("new_value")),
                row.getTimestamp("occurred_at").toInstant());
    }

    /**
     * @param value JSON, o null.
     * @return su texto, o null.
     */
    private static String text(JsonNode value) {
        return value == null || value.isNull() ? null : value.toString();
    }

    /**
     * @param value texto JSON, o null.
     * @return el JSON, o null.
     */
    private JsonNode tree(String value) {
        return value == null ? null : json.readTree(value);
    }
}
