package com.app.orderservice.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** Lee lo que AuthService publica en Redis. */
@Component
public class RedisSessionRegistry implements SessionRegistry {

    private final StringRedisTemplate redis;

    RedisSessionRegistry(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * @param token token.
     * @return true si la sesión sigue abierta y la versión de la cuenta coincide.
     */
    @Override
    public boolean isActive(Jwt token) {
        if (Boolean.TRUE.equals(redis.hasKey("session:closed:" + token.getClaimAsString("sessionId")))) {
            return false;
        }
        // Si no está la versión, se niega: no se puede saber si el token fue anulado.
        var version = redis.opsForValue().get("account:version:" + token.getSubject());
        return String.valueOf((Object) token.getClaim("accountVersion")).equals(version);
    }
}
