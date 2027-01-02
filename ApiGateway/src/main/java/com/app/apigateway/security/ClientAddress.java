package com.app.apigateway.security;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

/** Decide de qué dirección es cada petición, que es por la que se cuenta el límite. */
public class ClientAddress {

    private static final Pattern address = Pattern.compile("[0-9a-fA-F.:]{2,45}");

    private final boolean trustedProxy;
    private final String proxyHeader;
    private final byte[] webSecret;

    public ClientAddress(boolean trustedProxy, String proxyHeader, String webSecret) {
        this.trustedProxy = trustedProxy;
        this.proxyHeader = proxyHeader;
        this.webSecret = webSecret.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @param request petición.
     * @return la IP del visitante: la que manda ApiGateway si lo demuestra, o la de la conexión.
     */
    public String of(HttpServletRequest request) {
        // El servidor de la web pide en nombre de muchos visitantes: si demuestra serlo, dice de cuál.
        var visitor = request.getHeader("X-Client-Ip");
        if (fromWeb(request) && valid(visitor)) {
            return visitor;
        }
        if (!trustedProxy) {
            return request.getRemoteAddr();
        }
        if (!proxyHeader.isBlank()) {
            var named = request.getHeader(proxyHeader);
            if (valid(named)) {
                return named;
            }
        }
        // La última dirección de la lista es la que vio el proxy más cercano.
        var forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null) {
            var list = forwarded.split(",");
            return list[list.length - 1].strip();
        }
        return request.getRemoteAddr();
    }

    private boolean fromWeb(HttpServletRequest request) {
        var received = request.getHeader("X-Web-Secret");
        return webSecret.length > 0 && received != null
                && MessageDigest.isEqual(webSecret, received.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean valid(String value) {
        return value != null && address.matcher(value).matches();
    }
}
