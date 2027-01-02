package com.app.mediaservice.config;

import java.net.URI;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
@EnableScheduling
public class BeansConfig {

    /** @return el reloj en UTC que usa el servicio (las pruebas lo sustituyen). */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Las claves salen de las variables AWS_* o del rol de la máquina, nunca del código. */
    @Bean
    S3Client s3Client(AppProperties properties) {
        var client = S3Client.builder().region(Region.of(properties.region()));
        var endpoint = properties.s3Endpoint();
        // Solo en desarrollo: S3 simulado.
        if (endpoint != null && !endpoint.isBlank()) {
            client.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
        }
        return client.build();
    }
}
