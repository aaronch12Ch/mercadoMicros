package com.app.apigateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.web.filter.OncePerRequestFilter;

public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final long maxBytes = 1_048_576;
    private static final long maxImageBytes = 6L * 1_048_576;

    private final RequestCounter counter;
    private final int limit;
    private final String secret;
    private final boolean trustedProxy;

    public RateLimitFilter(RequestCounter counter, int limit, String secret, boolean trustedProxy) {
        this.counter = counter;
        this.limit = limit;
        this.secret = secret;
        this.trustedProxy = trustedProxy;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var allowed = request.getRequestURI().startsWith("/api/v1/media/") ? maxImageBytes : maxBytes;
        if (request.getContentLengthLong() > allowed) {
            response.setStatus(413);
            return;
        }
        // Sin longitud declarada no se puede comprobar el tamaño.
        if (request.getHeader("Transfer-Encoding") != null) {
            response.setStatus(411);
            return;
        }
        var address = address(request);
        try {
            if (counter.count(address) > limit) {
                response.setStatus(429);
                response.setHeader("Retry-After", "60");
                return;
            }
        } catch (DataAccessException unavailable) {
            // Sin Redis se deja pasar para no tirar la página pública.
            log.error("event=rate_limit_unavailable");
        }
        chain.doFilter(new TrustedHeadersRequest(request, address, secret, UUID.randomUUID().toString()), response);
    }

    // Detrás de un proxy propio, la última dirección de la lista es la que él vio.
    private String address(HttpServletRequest request) {
        var forwarded = request.getHeader("X-Forwarded-For");
        if (trustedProxy && forwarded != null) {
            var list = forwarded.split(",");
            return list[list.length - 1].strip();
        }
        return request.getRemoteAddr();
    }
}
