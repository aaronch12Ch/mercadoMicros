package com.app.authservice.config;

import java.time.Clock;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@EnableConfigurationProperties(AppProperties.class)
public class BeansConfig {

    /** @return el reloj en UTC que usa el servicio (las pruebas lo sustituyen). */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** @return el ejecutor para tareas en segundo plano. */
    @Bean
    Executor background() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    /** @return el cifrador de contraseñas (BCrypt, costo 12). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
