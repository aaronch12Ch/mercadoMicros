package com.app.marketservice.service;

import com.app.marketservice.config.AppProperties;
import com.app.marketservice.exception.ApiException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpUserDirectory implements UserDirectory {

    private final RestClient client;

    HttpUserDirectory(AppProperties properties) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().requestFactory(factory)
                .baseUrl(properties.authUrl())
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", properties.serviceSecret())
                .build();
    }

    private record Found(List<String> roles) {
    }

    /**
     * @param userId usuario.
     * @return true si es trabajador; error 503 si no se puede saber.
     */
    @Override
    public boolean isWorker(long userId) {
        try {
            var found = client.get().uri("/internal/users/{id}", userId).retrieve().body(Found.class);
            return found != null && found.roles().contains("WORKER");
        } catch (HttpClientErrorException.NotFound missing) {
            return false;
        } catch (RestClientException failure) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No pudimos comprobar la cuenta. Intenta más tarde.");
        }
    }
}
