package com.app.mediaservice.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LetterRepository {

    private final JdbcClient jdbc;

    LetterRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Registra una carta ya guardada.
     * @param ownerType local o mercado.
     * @param ownerId su id.
     * @param key ruta en S3.
     * @param contentType tipo de archivo.
     * @param signer quién firmó.
     * @param signedOn fecha de la firma.
     * @param userId quién la subió.
     */
    public void add(OwnerType ownerType, long ownerId, String key, String contentType, String signer, LocalDate signedOn, long userId) {
        jdbc.sql("""
                INSERT INTO letters (owner_type, owner_id, object_key, content_type, signer, signed_on, uploaded_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)""")
                .params(ownerType.name(), ownerId, key, contentType, signer, signedOn, userId).update();
    }

    /** @return las cartas, las nuevas primero. */
    public List<Letter> all() {
        return jdbc.sql("SELECT * FROM letters ORDER BY owner_type, owner_id, id DESC")
                .query((row, number) -> new Letter(row.getLong("id"),
                        OwnerType.valueOf(row.getString("owner_type")), row.getLong("owner_id"),
                        row.getString("signer"), row.getDate("signed_on").toLocalDate(),
                        row.getTimestamp("uploaded_at").toInstant()))
                .list();
    }

    /**
     * @param id carta.
     * @return dónde está y de qué tipo es.
     */
    public Optional<Stored> find(long id) {
        return jdbc.sql("SELECT object_key, content_type FROM letters WHERE id = ?").param(id)
                .query(Stored.class).optional();
    }

    public enum OwnerType {
        STALL, MARKET
    }

    public record Letter(long id, OwnerType ownerType, long ownerId, String signer, LocalDate signedOn, Instant uploadedAt) {
    }

    public record Stored(String objectKey, String contentType) {
    }
}
