package com.app.auditservice.service;

import com.app.auditservice.config.AppProperties;
import com.app.auditservice.model.Author;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpAuthors implements Authors {

    private static final Logger log = LoggerFactory.getLogger(HttpAuthors.class);

    private final RestClient client;

    HttpAuthors(AppProperties properties) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().requestFactory(factory)
                .baseUrl(properties.authUrl())
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", properties.serviceSecret())
                .build();
    }

    /**
     * @param userId usuario.
     * @return su nombre y correo, o «desconocido» si AuthService no contesta.
     */
    @Override
    public Author find(long userId) {
        try {
            return client.get().uri("/internal/users/{id}/author", userId).retrieve().body(Author.class);
        } catch (RestClientException failure) {
            log.warn("event=author_unknown userId={} error={}", userId, failure.getClass().getName());
            return new Author("desconocido", "");
        }
    }
}
