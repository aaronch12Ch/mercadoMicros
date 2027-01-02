package com.app.authservice.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class DeviceRepository {

    private final JdbcClient jdbc;

    DeviceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Hace esperar a otro acceso de la misma cuenta, para que dos a la vez no pasen del límite.
     * @param userId usuario.
     */
    public void lockAccount(long userId) {
        jdbc.sql("SELECT id FROM users WHERE id = ? FOR UPDATE").param(userId).query(Long.class).optional();
    }

    /**
     * Cambiar la contraseña o el rol sube la versión de la cuenta y olvida los teléfonos.
     * @param userId usuario.
     * @param accountVersion versión vigente de la cuenta.
     */
    public void deleteOutdated(long userId, int accountVersion) {
        jdbc.sql("DELETE FROM devices WHERE user_id = ? AND account_version <> ?").params(userId, accountVersion).update();
    }

    /**
     * @param userId usuario.
     * @return sus teléfonos, el usado más reciente primero.
     */
    public List<Device> of(long userId) {
        return jdbc.sql("SELECT * FROM devices WHERE user_id = ? ORDER BY last_used_at DESC, id DESC").param(userId)
                .query((row, number) -> new Device(row.getLong("id"), row.getString("token_hash"), row.getString("name"),
                        row.getString("session_id"), row.getTimestamp("verified_at").toInstant(),
                        row.getTimestamp("last_used_at").toInstant()))
                .list();
    }

    /**
     * @param userId usuario.
     * @param tokenHash huella de la llave del teléfono.
     * @return ese teléfono, si está registrado.
     */
    public Optional<Device> find(long userId, String tokenHash) {
        return of(userId).stream().filter(device -> device.tokenHash().equals(tokenHash)).findFirst();
    }

    /**
     * Registra un teléfono.
     * @param userId usuario.
     * @param tokenHash huella de su llave.
     * @param name nombre del equipo.
     * @param accountVersion versión de la cuenta.
     * @param sessionId sesión que abrió.
     * @param now momento actual.
     */
    public void add(long userId, String tokenHash, String name, int accountVersion, String sessionId, Instant now) {
        jdbc.sql("""
                INSERT INTO devices (user_id, token_hash, name, account_version, session_id, verified_at, last_used_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""")
                .params(userId, tokenHash, name, accountVersion, sessionId, Timestamp.from(now), Timestamp.from(now))
                .update();
    }

    /**
     * Anota que un teléfono entró.
     * @param id teléfono.
     * @param sessionId sesión que abrió.
     * @param verifiedAt última vez que confirmó código.
     * @param now momento actual.
     */
    public void used(long id, String sessionId, Instant verifiedAt, Instant now) {
        jdbc.sql("UPDATE devices SET session_id = ?, verified_at = ?, last_used_at = ? WHERE id = ?")
                .params(sessionId, Timestamp.from(verifiedAt), Timestamp.from(now), id).update();
    }

    /** @param id teléfono que se borra. */
    public void delete(long id) {
        jdbc.sql("DELETE FROM devices WHERE id = ?").param(id).update();
    }

    public record Device(long id, String tokenHash, String name, String sessionId, Instant verifiedAt,
            Instant lastUsedAt) {
    }
}
