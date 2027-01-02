package com.app.orderservice.config;

import com.app.orderservice.security.ServiceSecretFilter;
import com.app.orderservice.security.SessionRegistry;
import com.app.orderservice.security.TokenFilter;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(AppProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder decoder, SessionRegistry sessions,
            ServiceSecretFilter serviceSecret)
            throws Exception {
        return http
                // La API no usa cookies de sesión, así que no hay nada que un CSRF pueda aprovechar.
                .csrf(csrf -> csrf.disable()) // nosemgrep
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new TokenFilter(decoder, sessions), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(serviceSecret, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                        .requestMatchers("/internal/**").hasRole("SERVICE")
                        .requestMatchers("/api/v1/stall-orders", "/api/v1/stall-orders/*/*").hasRole("WORKER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders", "/api/v1/orders/*/continue")
                        .hasRole("CLIENT")
                        .requestMatchers("/api/v1/orders", "/api/v1/orders/*", "/api/v1/orders/*/cancel")
                        .hasAnyRole("CLIENT", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/*/payment-report").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/*/payment-confirmation").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payment-account").hasAnyRole("CLIENT", "ADMIN")
                        .requestMatchers("/api/v1/payment-account", "/api/v1/settlements", "/api/v1/settlements/**")
                        .hasRole("ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
    }

    @Bean
    FilterRegistrationBean<ServiceSecretFilter> serviceSecretRegistration(ServiceSecretFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /** Solo tiene la clave pública: puede comprobar un token, no crearlo. */
    @Bean
    JwtDecoder jwtDecoder(AppProperties properties) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(properties.authUrl() + "/.well-known/jwks.json").build();
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                values -> values != null && values.contains(properties.audience()));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(properties.issuer()), audience));
        return decoder;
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
