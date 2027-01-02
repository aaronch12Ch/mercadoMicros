package com.app.apigateway.config;

import com.app.apigateway.security.ClientAddress;
import com.app.apigateway.security.RateLimitFilter;
import com.app.apigateway.security.RequestCounter;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, RequestCounter counter,
            @Value("${app.requests-per-minute}") int limit,
            @Value("${app.gateway-secret}") String secret,
            @Value("${app.trusted-proxy}") boolean trustedProxy,
            @Value("${app.client-ip-header}") String clientIpHeader,
            @Value("${app.web-secret}") String webSecret) throws Exception {
        if (secret.isBlank()) {
            throw new IllegalStateException("Falta la variable GATEWAY_SECRET");
        }
        return http
                // La API no usa cookies de sesión, así que no hay nada que un CSRF pueda aprovechar.
                .csrf(csrf -> csrf.disable()) // nosemgrep
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterAfter(new RateLimitFilter(counter, limit, secret,
                        new ClientAddress(trustedProxy, clientIpHeader, webSecret)), HeaderWriterFilter.class)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                        // Cada servicio comprueba los permisos de sus rutas.
                        .requestMatchers("/api/v1/auth/**", "/api/v1/users", "/api/v1/users/**", "/api/v1/zones",
                                "/api/v1/zones/**", "/api/v1/markets", "/api/v1/markets/**", "/api/v1/stalls",
                                "/api/v1/stalls/**", "/api/v1/categories", "/api/v1/categories/**",
                                "/api/v1/products", "/api/v1/products/**", "/api/v1/media/**",
                                "/api/v1/orders", "/api/v1/orders/**", "/api/v1/stall-orders",
                                "/api/v1/stall-orders/**", "/api/v1/deliveries/**",
                                "/api/v1/rewards/**", "/api/v1/audit", "/api/v1/payment-account",
                                "/api/v1/settlements", "/api/v1/settlements/**")
                        .permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors-origins}") String origins) {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::strip).toList());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        cors.setExposedHeaders(List.of("Retry-After"));
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    /**
     * Sin este bean, Spring crea un usuario con contraseña aleatoria y la escribe en los registros.
     * @return un almacén de usuarios vacío.
     */
    @Bean
    UserDetailsService userDetailsService() {
        return new InMemoryUserDetailsManager();
    }
}
