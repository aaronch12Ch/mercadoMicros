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

    /**
     * La cabecera con la IP solo se cree si la petición demuestra venir de ApiGateway.
     * @param request petición.
     * @return la IP del visitante: la que manda ApiGateway si lo demuestra, o la de la conexión.
     */
    public String of(HttpServletRequest request) {
        var forwarded = request.getHeader("X-Client-Ip");
        if (forwarded != null && fromGateway(request)) {
            return forwarded;
        }
        return request.getRemoteAddr();
    }

    /**
     * @param request petición.
     * @return true si trae el secreto de ApiGateway.
     */
    public boolean fromGateway(HttpServletRequest request) {
        var proof = request.getHeader("X-Gateway-Secret");
        return proof != null && MessageDigest.isEqual(secret, proof.getBytes(StandardCharsets.UTF_8));
    }
}
