package com.app.authservice.security;

import com.app.authservice.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.stereotype.Component;

@Component
public class ClientAddress {

    private final byte[] secret;

    ClientAddress(AppProperties properties) {
        secret = properties.gatewaySecret().getBytes(StandardCharsets.UTF_8);
    }

    /** La cabecera con la IP solo se cree si la petición demuestra venir de ApiGateway. */
    public String of(HttpServletRequest request) {
        var forwarded = request.getHeader("X-Client-Ip");
        if (forwarded != null && fromGateway(request)) {
            return forwarded;
        }
        return request.getRemoteAddr();
    }

    public boolean fromGateway(HttpServletRequest request) {
        var proof = request.getHeader("X-Gateway-Secret");
        return proof != null && MessageDigest.isEqual(secret, proof.getBytes(StandardCharsets.UTF_8));
    }
}
