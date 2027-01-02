package com.app.authservice.config;

import com.app.authservice.security.ClientAddress;
import com.app.authservice.security.GatewayOnlyFilter;
import com.app.authservice.security.ServiceSecretFilter;
import com.app.authservice.security.SessionFilter;
import com.app.authservice.security.TokenService;
import com.app.authservice.service.SessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /**
     * Define qué rutas son públicas, cuáles piden sesión y qué rol exige cada una.
     * @param http configurador de seguridad.
     * @param tokens lector de tokens.
     * @param sessions sesiones.
     * @param properties configuración.
     * @param clientAddress identifica a ApiGateway.
     * @return la cadena de filtros.
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, TokenService tokens, SessionService sessions,
            AppProperties properties, ClientAddress clientAddress) throws Exception {
        return http
                // La API no usa cookies de sesión, así que no hay nada que un CSRF pueda aprovechar.
                .csrf(csrf -> csrf.disable()) // nosemgrep
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new GatewayOnlyFilter(clientAddress), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new SessionFilter(tokens, sessions), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new ServiceSecretFilter(properties.serviceSecret()),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/.well-known/jwks.json", "/error")
                        .permitAll()
                        .requestMatchers("/api/v1/auth/register", "/api/v1/auth/activate", "/api/v1/auth/login",
                                "/api/v1/auth/login/verify", "/api/v1/auth/login/resend",
                                "/api/v1/auth/password/recover")
                        .permitAll()
                        .requestMatchers("/api/v1/auth/session/renew", "/api/v1/auth/logout", "/api/v1/auth/password")
                        .authenticated()
                        .requestMatchers("/api/v1/auth/devices", "/api/v1/auth/devices/*").hasRole("CLIENT")
                        .requestMatchers("/api/v1/users", "/api/v1/users/**").hasRole("ADMIN")
                        .requestMatchers("/internal/users/*", "/internal/users/*/author").hasRole("SERVICE")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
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
