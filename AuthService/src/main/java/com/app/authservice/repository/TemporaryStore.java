package com.app.authservice.repository;

import java.time.Duration;
import java.util.Optional;

/** Datos que caducan: códigos, bloqueos y sesiones cerradas. */
public interface TemporaryStore {

    void put(String key, String value, Duration ttl);

    /** Guarda el número salvo que ya haya uno mayor, para que una escritura atrasada no lo regrese. */
    void raise(String key, long value, Duration ttl);

    Optional<String> get(String key);

    /** Devuelve true solo a quien realmente lo borró. */
    boolean delete(String key);

    /** La caducidad se fija al crear el contador. */
    long increment(String key, Duration ttl);

    void decrement(String key);

    void expire(String key, Duration ttl);

    Duration timeToLive(String key);
}
