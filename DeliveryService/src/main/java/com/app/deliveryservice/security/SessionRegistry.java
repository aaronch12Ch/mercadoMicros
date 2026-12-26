package com.app.deliveryservice.security;

import org.springframework.security.oauth2.jwt.Jwt;

public interface SessionRegistry {

    /** Falso si la sesión se cerró o la cuenta cambió después de emitir el token. */
    boolean isActive(Jwt token);
}
