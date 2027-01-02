package com.app.authservice.repository;

import com.app.authservice.model.Account;
import com.app.authservice.model.LinkPurpose;
import com.app.authservice.model.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    // Los roles van en la misma consulta: una segunda consulta por fila pediría otra conexión sin soltar la
    // primera y, con varias peticiones a la vez, el pool se quedaría trabado.
    private static final String selectAccounts = """
            SELECT users.*, ARRAY(SELECT r.name FROM roles r JOIN user_roles u ON u.role_id = r.id
                WHERE u.user_id = users.id) AS role_names
            FROM users""";

    private final JdbcClient jdbc;

    AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param email correo ya normalizado.
     * @return la cuenta, si existe.
     */
    public Optional<Account> findByEmail(String email) {
        return jdbc.sql(selectAccounts + " WHERE lower(email) = ?").param(email).query(this::map).optional();
    }

    /**
     * @param id id del usuario.
     * @return la cuenta, si existe.
     */
    public Optional<Account> findById(long id) {
        return jdbc.sql(selectAccounts + " WHERE id = ?").param(id).query(this::map).optional();
    }

    /**
     * Crea una cuenta con su rol.
     * @param name nombre.
     * @param email correo.
     * @param phone teléfono, o null.
     * @param passwordHash contraseña cifrada, o null.
     * @param enabled si ya puede entrar.
     * @param role rol.
     * @return el id nuevo.
     */
    public long create(String name, String email, String phone, String passwordHash, boolean enabled, Role role) {
        long id = jdbc.sql("""
                INSERT INTO users (name, email, phone, password_hash, enabled)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(name, email, phone, passwordHash, enabled)
                .query(Long.class).single();
        jdbc.sql("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)").params(id, role.id()).update();
        return id;
    }

    /**
     * Guarda que la persona aceptó el aviso y los términos.
     * @param userId usuario.
     * @param email correo.
     * @param version versión aceptada.
     * @param ip desde dónde.
     * @param at cuándo.
     */
    public void recordConsent(long userId, String email, String version, String ip, Instant at) {
        jdbc.sql("INSERT INTO consents (user_id, email, version, ip, accepted_at) VALUES (?, ?, ?, ?, ?)")
                .params(userId, email, version, ip.length() > 45 ? ip.substring(0, 45) : ip, Timestamp.from(at))
                .update();
    }

    /**
     * Rehace un registro que nunca se confirmó.
     * @param id usuario.
     * @param name nombre.
     * @param phone teléfono.
     * @param passwordHash contraseña cifrada.
     */
    public void replacePending(long id, String name, String phone, String passwordHash) {
        jdbc.sql("UPDATE users SET name = ?, phone = ?, password_hash = ? WHERE id = ? AND NOT enabled")
                .params(name, phone, passwordHash, id).update();
    }

    /**
     * Guarda la huella de un enlace de un solo uso.
     * @param id usuario.
     * @param purpose para qué es.
     * @param linkHash huella.
     * @param expiresAt cuándo vence.
     */
    public void saveLink(long id, LinkPurpose purpose, String linkHash, Instant expiresAt) {
        jdbc.sql("UPDATE users SET link_hash = ?, link_purpose = ?, link_expires_at = ? WHERE id = ?")
                .params(linkHash, purpose.name(), Timestamp.from(expiresAt), id).update();
    }

    /**
     * Vence un enlace de inmediato.
     * @param linkHash huella.
     * @param now momento actual.
     */
    public void expireLink(String linkHash, Instant now) {
        jdbc.sql("UPDATE users SET link_expires_at = ? WHERE link_hash = ?")
                .params(Timestamp.from(now), linkHash).update();
    }

    /**
     * @param linkHash huella del enlace.
     * @param now momento actual.
     * @return la cuenta, si el enlace sigue vigente.
     */
    public Optional<Account> findByLink(String linkHash, Instant now) {
        return jdbc.sql(selectAccounts + " WHERE link_hash = ? AND link_expires_at > ?")
                .params(linkHash, Timestamp.from(now)).query(this::map).optional();
    }

    /**
     * Gasta el enlace en la misma sentencia para que no se pueda usar dos veces.
     * @param linkHash huella del enlace.
     * @param now momento actual.
     * @param newPasswordHash contraseña nueva, o null para conservar la actual.
     * @return true si el enlace valía y se usó.
     */
    public boolean useLink(String linkHash, Instant now, String newPasswordHash) {
        return jdbc.sql("""
                UPDATE users SET enabled = TRUE, link_hash = NULL, link_purpose = NULL, link_expires_at = NULL,
                    account_version = account_version + 1,
                    password_hash = COALESCE(CAST(? AS VARCHAR), password_hash)
                WHERE link_hash = ? AND link_expires_at > ?""")
                .params(newPasswordHash, linkHash, Timestamp.from(now)).update() == 1;
    }

    /**
     * Cambia la contraseña; anula enlaces y sesiones anteriores.
     * @param id usuario.
     * @param passwordHash contraseña cifrada.
     */
    public void changePassword(long id, String passwordHash) {
        jdbc.sql("""
                UPDATE users SET password_hash = ?, account_version = account_version + 1,
                    link_hash = NULL, link_purpose = NULL, link_expires_at = NULL
                WHERE id = ?""")
                .params(passwordHash, id).update();
    }

    /**
     * Sustituye el rol y anula las sesiones anteriores.
     * @param id usuario.
     * @param role rol nuevo.
     */
    public void changeRole(long id, Role role) {
        jdbc.sql("DELETE FROM user_roles WHERE user_id = ?").param(id).update();
        jdbc.sql("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)").params(id, role.id()).update();
        jdbc.sql("UPDATE users SET account_version = account_version + 1 WHERE id = ?").param(id).update();
    }

    /**
     * Borra una cuenta.
     * @param id usuario.
     */
    public void delete(long id) {
        jdbc.sql("DELETE FROM users WHERE id = ?").param(id).update();
    }

    /**
     * @param page número de página.
     * @param size cuántos por página.
     * @return las cuentas de esa página.
     */
    public List<Account> page(int page, int size) {
        return jdbc.sql(selectAccounts + " ORDER BY id LIMIT ? OFFSET ?")
                .params(size, (long) page * size).query(this::map).list();
    }

    /**
     * Convierte una fila en una cuenta.
     * @param row fila.
     * @param number posición.
     * @return la cuenta con sus roles.
     */
    private Account map(ResultSet row, int number) throws SQLException {
        var roles = EnumSet.noneOf(Role.class);
        for (var name : (String[]) row.getArray("role_names").getArray()) {
            roles.add(Role.valueOf(name));
        }
        var expires = row.getTimestamp("link_expires_at");
        var purpose = row.getString("link_purpose");
        return new Account(row.getLong("id"), row.getString("name"), row.getString("email"), row.getString("phone"),
                row.getString("password_hash"),
                row.getBoolean("enabled"), row.getInt("account_version"),
                purpose == null ? null : LinkPurpose.valueOf(purpose),
                expires == null ? null : expires.toInstant(), roles);
    }
}
