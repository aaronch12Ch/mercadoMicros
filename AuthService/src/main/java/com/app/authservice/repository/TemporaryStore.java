package com.app.authservice.repository;

import java.time.Duration;
import java.util.Optional;

/** Datos que caducan: códigos, bloqueos y sesiones cerradas. */
public interface TemporaryStore {

    /**
     * Guarda un dato que caduca.
     * @param key clave.
     * @param value valor.
     * @param ttl cuánto dura.
     */
    void put(String key, String value, Duration ttl);

    /**
     * Guarda el número salvo que ya haya uno mayor.
     * Guarda el número salvo que ya haya uno mayor, para que una escritura atrasada no lo regrese.
     * @param key clave.
     * @param value número.
     * @param ttl cuánto dura.
     */
    void raise(String key, long value, Duration ttl);

    /**
     * @param key clave.
     * @return el valor, si existe.
     */
    Optional<String> get(String key);

    /**
     * Devuelve true solo a quien realmente lo borró.
     * @param key clave.
     * @return true solo a quien realmente lo borró.
     */
    boolean delete(String key);

    /**
     * Suma uno a un contador.
     * La caducidad se fija al crear el contador.
     * @param key clave.
     * @param ttl caducidad que se fija al crearlo.
     * @return el valor del contador.
     */
    long increment(String key, Duration ttl);

    /**
     * Resta uno a un contador.
     * @param key clave.
     */
    void decrement(String key);

    /**
     * Cambia la caducidad de un dato.
     * @param key clave.
     * @param ttl tiempo nuevo.
     */
    void expire(String key, Duration ttl);

    /**
     * @param key clave.
     * @return cuánto le queda de vida.
     */
    Duration timeToLive(String key);
}
