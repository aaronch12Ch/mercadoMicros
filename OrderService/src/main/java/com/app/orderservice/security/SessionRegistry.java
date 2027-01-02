package com.app.orderservice.security;

import org.springframework.security.oauth2.jwt.Jwt;

public interface SessionRegistry {

    /**
     * Falso si la sesión se cerró o la cuenta cambió después de emitir el token.
     * @param token token.
     * @return false si la sesión se cerró o la cuenta cambió.
     */
    boolean isActive(Jwt token);
}
