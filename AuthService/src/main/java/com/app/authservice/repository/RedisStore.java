package com.app.authservice.repository;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

@Component
public class RedisStore implements TemporaryStore {

    // En un script para que el contador nunca quede sin caducidad.
    private static final RedisScript<Long> increment = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return count""", Long.class);

    private static final RedisScript<Long> decrement = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[1]) == 1 then return redis.call('DECR', KEYS[1]) end
            return 0""", Long.class);

    // Comparar y guardar en un solo paso: entre dos peticiones no puede colarse una versión vieja.
    private static final RedisScript<Long> raise = new DefaultRedisScript<>("""
            local current = redis.call('GET', KEYS[1])
            if current and tonumber(current) > tonumber(ARGV[1]) then return 0 end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return 1""", Long.class);

    private final StringRedisTemplate redis;

    public RedisStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Guarda un dato que caduca.
     * @param key clave.
     * @param value valor.
     * @param ttl cuánto dura.
     */
    @Override
    public void put(String key, String value, Duration ttl) {
        redis.opsForValue().set(key, value, ttl);
    }

    /**
     * Guarda el número solo si no hay uno mayor.
     * @param key clave.
     * @param value número.
     * @param ttl cuánto dura.
     */
    @Override
    public void raise(String key, long value, Duration ttl) {
        redis.execute(raise, List.of(key), String.valueOf(value), String.valueOf(ttl.toMillis()));
    }

    /**
     * @param key clave.
     * @return el valor, si existe y no ha caducado.
     */
    @Override
    public Optional<String> get(String key) {
        return Optional.ofNullable(redis.opsForValue().get(key));
    }

    /**
     * @param key clave.
     * @return true solo si esta llamada lo borró.
     */
    @Override
    public boolean delete(String key) {
        return Boolean.TRUE.equals(redis.delete(key));
    }

    /**
     * Suma uno a un contador; la caducidad se fija al crearlo.
     * @param key clave.
     * @param ttl cuánto dura.
     * @return el valor del contador.
     */
    @Override
    public long increment(String key, Duration ttl) {
        return redis.execute(increment, List.of(key), String.valueOf(ttl.toMillis()));
    }

    /**
     * Resta uno al contador, si existe.
     * @param key clave.
     */
    @Override
    public void decrement(String key) {
        redis.execute(decrement, List.of(key));
    }

    /**
     * Cambia cuánto le queda de vida a un dato.
     * @param key clave.
     * @param ttl tiempo nuevo.
     */
    @Override
    public void expire(String key, Duration ttl) {
        redis.expire(key, ttl);
    }

    /**
     * @param key clave.
     * @return cuánto le queda; cero si no existe.
     */
    @Override
    public Duration timeToLive(String key) {
        return Duration.ofMillis(Math.max(0, redis.getExpire(key, TimeUnit.MILLISECONDS)));
    }
}
