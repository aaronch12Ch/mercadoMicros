package com.app.authservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * El servicio tiene dirección pública, pero su API solo atiende a ApiGateway: así no se pueden saltar sus
 * límites de peticiones y de tamaño.
 */
public class GatewayOnlyFilter extends OncePerRequestFilter {

    private final ClientAddress gateway;

    public GatewayOnlyFilter(ClientAddress gateway) {
        this.gateway = gateway;
    }

    /**
     * @param request petición.
     * @return true si la ruta no es de la API y no hay que revisarla.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/");
    }

    /**
     * Rechaza con 403 las peticiones a la API que no vengan de ApiGateway.
     * @param request petición.
     * @param response respuesta.
     * @param chain siguientes filtros.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!gateway.fromGateway(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        chain.doFilter(request, response);
    }
}
