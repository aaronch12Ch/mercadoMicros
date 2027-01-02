package com.app.deliveryservice.security;

import com.app.deliveryservice.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ServiceSecretFilter extends OncePerRequestFilter {

    private final byte[] secret;

    ServiceSecretFilter(AppProperties properties) {
        this.secret = properties.serviceSecret().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @param request petición.
     * @return true si la ruta no es interna.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/");
    }

    /**
     * Reconoce a otro servicio propio por su secreto.
     * @param request petición.
     * @param response respuesta.
     * @param chain siguientes filtros.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var received = request.getHeader("X-Service-Secret");
        if (received != null && MessageDigest.isEqual(secret, received.getBytes(StandardCharsets.UTF_8))) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "service", null, List.of(new SimpleGrantedAuthority("ROLE_SERVICE"))));
        }
        chain.doFilter(request, response);
    }
}
