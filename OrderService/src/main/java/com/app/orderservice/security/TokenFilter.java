package com.app.orderservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;

public class TokenFilter extends OncePerRequestFilter {

    private final JwtDecoder decoder;
    private final SessionRegistry sessions;

    public TokenFilter(JwtDecoder decoder, SessionRegistry sessions) {
        this.decoder = decoder;
        this.sessions = sessions;
    }

    /**
     * Lee el token; si es válido y la sesión sigue abierta, identifica a la persona.
     * @param request petición.
     * @param response respuesta (503 si no se puede comprobar).
     * @param chain siguientes filtros.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            try {
                var token = decoder.decode(header.substring(7));
                if (sessions.isActive(token)) {
                    var authorities = token.getClaimAsStringList("roles").stream()
                            .map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
                    SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(token, null, authorities));
                }
            } catch (JwtException invalid) {
                SecurityContextHolder.clearContext();
            } catch (DataAccessException unavailable) {
                response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
