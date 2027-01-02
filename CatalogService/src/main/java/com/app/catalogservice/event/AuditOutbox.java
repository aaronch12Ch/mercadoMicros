package com.app.catalogservice.event;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cambios para el historial. Se guardan en la misma transacción que el cambio y salen después: si RabbitMQ está
 * caído, esperan aquí. Las tablas y columnas que recibe son siempre constantes del código.
 */
@Component
public class AuditOutbox {

    private static final Logger log = LoggerFactory.getLogger(AuditOutbox.class);

    private final JdbcClient jdbc;
    private final RabbitTemplate rabbit;
    private final JsonMapper json;

    AuditOutbox(JdbcClient jdbc, RabbitTemplate rabbit, JsonMapper json) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.json = json;
    }

    private record Pending(UUID id, String routingKey, String payload) {
    }

    /**
     * Lee una fila tal como está, para guardarla en el historial.
     * La fila tal como está, o nulo si no existe.
     * @param table tabla.
     * @param key columna que la identifica.
     * @param id valor de esa columna.
     * @return la fila en JSON, o null si no existe.
     */
    public String snapshot(String table, String key, long id) {
        // La tabla y la columna son constantes del código; el valor va como parámetro.
        return jdbc.sql("SELECT to_jsonb(t)::text FROM " + table + " t WHERE " + key + " = ?") // nosemgrep
                .param(id).query(String.class).optional().orElse(null);
    }

    /**
     * Igual que la anterior, buscando por la columna id.
     * @param table tabla.
     * @param id id de la fila.
     * @return la fila en JSON, o null si no existe.
     */
    public String snapshot(String table, long id) {
        return snapshot(table, "id", id);
    }

    /**
     * @param value objeto.
     * @return su texto en JSON.
     */
    public String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    /**
     * Anota un cambio para el historial; sin una persona autenticada no anota nada.
     * @param entity tipo de registro.
     * @param action qué se hizo.
     * @param entityId id del registro.
     * @param stallId local afectado, o null.
     * @param before estado anterior en JSON, o null.
     * @param after estado nuevo en JSON, o null.
     */
    public void record(String entity, String action, long entityId, Long stallId, String before, String after) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt token)) {
            return;
        }
        var id = UUID.randomUUID();
        var key = "audit." + entity.toLowerCase(Locale.ROOT) + "." + action.toLowerCase(Locale.ROOT);
        jdbc.sql("""
                INSERT INTO audit_outbox (event_id, routing_key, payload)
                VALUES (:id, :key, jsonb_build_object('eventId', CAST(:id AS text), 'entity', CAST(:entity AS text),
                    'action', CAST(:action AS text), 'entityId', CAST(:entityId AS bigint),
                    'stallId', CAST(:stallId AS bigint), 'authorId', CAST(:authorId AS bigint),
                    'authorRole', CAST(:role AS text), 'oldValue', CAST(:before AS jsonb),
                    'newValue', CAST(:after AS jsonb), 'occurredAt', now()))""")
                .param("id", id).param("key", key).param("entity", entity).param("action", action)
                .param("entityId", entityId).param("stallId", stallId)
                .param("authorId", Long.parseLong(token.getSubject()))
                .param("role", String.join(",", roles(token))).param("before", before).param("after", after)
                .update();
    }

    /** Envía a RabbitMQ los cambios pendientes; si falla, se reintenta en la siguiente vuelta. */
    @Scheduled(fixedDelayString = "${app.audit-delay:PT5S}", initialDelayString = "${app.audit-delay:PT5S}")
    public void publish() {
        try {
            var pending = jdbc.sql("""
                    SELECT event_id, routing_key, payload::text AS payload FROM audit_outbox
                    WHERE published_at IS NULL ORDER BY created_at LIMIT 100""")
                    .query((row, number) -> new Pending(row.getObject("event_id", UUID.class),
                            row.getString("routing_key"), row.getString("payload")))
                    .list();
            for (var event : pending) {
                var message = MessageBuilder.withBody(event.payload().getBytes(StandardCharsets.UTF_8)).build();
                rabbit.invoke(channel -> {
                    channel.send(AuditTopology.exchange, event.routingKey(), message);
                    channel.waitForConfirmsOrDie(5_000);
                    return null;
                });
                jdbc.sql("UPDATE audit_outbox SET published_at = now() WHERE event_id = ?").param(event.id())
                        .update();
            }
        } catch (RuntimeException failure) {
            log.error("event=audit_publish_failed error={}", failure.getClass().getName());
        }
    }

    /**
     * @param token token de la persona.
     * @return sus roles, o lista vacía.
     */
    private static List<String> roles(Jwt token) {
        var roles = token.getClaimAsStringList("roles");
        return roles == null ? List.of() : roles;
    }
}
