package com.app.mediaservice.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MediaRepository {

    private final JdbcClient jdbc;

    MediaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void add(String key, String contentType, long userId, Instant now) {
        jdbc.sql("INSERT INTO media_files (file_key, content_type, uploaded_by, unused_since) VALUES (?, ?, ?, ?)")
                .params(key, contentType, userId, Timestamp.from(now)).update();
    }

    public List<String> keysAfter(String last, int size) {
        return jdbc.sql("SELECT file_key FROM media_files WHERE file_key > ? ORDER BY file_key LIMIT ?")
                .params(last, size).query(String.class).list();
    }

    public void used(String key) {
        jdbc.sql("UPDATE media_files SET attached = TRUE, unused_since = NULL WHERE file_key = ?")
                .param(key).update();
    }

    public void unused(String key, Instant now) {
        jdbc.sql("""
                UPDATE media_files SET attached = FALSE, unused_since = COALESCE(unused_since, ?)
                WHERE file_key = ?""")
                .params(Timestamp.from(now), key).update();
    }

    public boolean unusedBefore(String key, Instant limit) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM media_files WHERE file_key = ? AND unused_since < ?)")
                .params(key, Timestamp.from(limit)).query(Boolean.class).single();
    }

    public void remove(String key) {
        jdbc.sql("DELETE FROM media_files WHERE file_key = ?").param(key).update();
    }
}
