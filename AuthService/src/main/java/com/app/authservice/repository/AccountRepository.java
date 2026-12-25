package com.app.authservice.repository;

import com.app.authservice.model.Account;
import com.app.authservice.model.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    private final JdbcClient jdbc;

    AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Account> findByEmail(String email) {
        return jdbc.sql("SELECT * FROM users WHERE lower(email) = ?").param(email).query(this::map).optional();
    }

    public Optional<Account> findById(long id) {
        return jdbc.sql("SELECT * FROM users WHERE id = ?").param(id).query(this::map).optional();
    }

    public long create(String name, String email, String phone, String passwordHash, boolean enabled, Role role) {
        long id = jdbc.sql("""
                INSERT INTO users (name, email, phone, password_hash, enabled)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(name, email, phone, passwordHash, enabled)
                .query(Long.class).single();
        jdbc.sql("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)").params(id, role.id()).update();
        return id;
    }

    public void replacePending(long id, String name, String phone, String passwordHash) {
        jdbc.sql("UPDATE users SET name = ?, phone = ?, password_hash = ? WHERE id = ? AND NOT enabled")
                .params(name, phone, passwordHash, id).update();
    }

    public void saveLink(long id, String linkHash, Instant expiresAt) {
        jdbc.sql("UPDATE users SET link_hash = ?, link_expires_at = ? WHERE id = ?")
                .params(linkHash, Timestamp.from(expiresAt), id).update();
    }

    /** Activa y gasta el enlace en una sola sentencia para que no se pueda usar dos veces. */
    public boolean activate(String linkHash, Instant now) {
        return jdbc.sql("""
                UPDATE users SET enabled = TRUE, link_hash = NULL, link_expires_at = NULL
                WHERE link_hash = ? AND link_expires_at > ?""")
                .params(linkHash, Timestamp.from(now)).update() == 1;
    }

    private Account map(ResultSet row, int number) throws SQLException {
        long id = row.getLong("id");
        var roles = EnumSet.noneOf(Role.class);
        jdbc.sql("SELECT r.name FROM roles r JOIN user_roles u ON u.role_id = r.id WHERE u.user_id = ?")
                .param(id).query(String.class).list().forEach(name -> roles.add(Role.valueOf(name)));
        var expires = row.getTimestamp("link_expires_at");
        return new Account(id, row.getString("name"), row.getString("email"), row.getString("password_hash"),
                row.getBoolean("enabled"), row.getInt("account_version"),
                expires == null ? null : expires.toInstant(), roles);
    }
}
