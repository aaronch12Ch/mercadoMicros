package com.app.authservice.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ConsentRepository {

    private final JdbcClient jdbc;

    ConsentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return hasta 20 aceptaciones sin archivar. */
    public List<Consent> pending() {
        return jdbc.sql("""
                SELECT id, user_id, email, version, ip, accepted_at FROM consents
                WHERE archived_at IS NULL ORDER BY id LIMIT 20""")
                .query((row, number) -> new Consent(row.getLong("id"), row.getLong("user_id"), row.getString("email"),
                        row.getString("version"), row.getString("ip"), row.getTimestamp("accepted_at").toInstant()))
                .list();
    }

    /**
     * @param id aceptación.
     * @param at cuándo se archivó.
     */
    public void markArchived(long id, Instant at) {
        jdbc.sql("UPDATE consents SET archived_at = ? WHERE id = ?").params(Timestamp.from(at), id).update();
    }

    public record Consent(long id, long userId, String email, String version, String ip, Instant acceptedAt) {
    }
}
