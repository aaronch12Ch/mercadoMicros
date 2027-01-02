package com.app.catalogservice.service;

import com.app.catalogservice.config.AppProperties;
import com.app.catalogservice.exception.ApiException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpStallDirectory implements StallDirectory {

    private final RestClient client;

    HttpStallDirectory(AppProperties properties) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().requestFactory(factory)
                .baseUrl(properties.marketUrl())
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", properties.serviceSecret())
                .build();
    }

    private record Member(long stallId) {
    }

    /**
     * @param userId trabajador.
     * @return su local, si tiene.
     */
    @Override
    public Optional<Long> stallOf(long userId) {
        return ask(() -> Optional.of(client.get().uri("/internal/members/{id}", userId)
                .retrieve().body(Member.class).stallId()), Optional.empty());
    }

    /**
     * @param stallId local.
     * @return true si existe.
     */
    @Override
    public boolean exists(long stallId) {
        return ask(() -> {
            client.get().uri("/api/v1/stalls/{id}", stallId).retrieve().toBodilessEntity();
            return true;
        }, false);
    }

    /**
     * @param marketId mercado.
     * @return los ids de sus locales.
     */
    @Override
    public List<Long> stallsOfMarket(long marketId) {
        return ask(() -> client.get().uri("/internal/markets/{id}/stalls", marketId)
                .retrieve().body(new ParameterizedTypeReference<List<Long>>() { }), List.of());
    }

    /**
     * @param call consulta.
     * @param whenMissing qué devolver si responde 404.
     * @return la respuesta; error 503 si no contesta.
     */
    private static <T> T ask(Supplier<T> call, T whenMissing) {
        try {
            return call.get();
        } catch (HttpClientErrorException.NotFound missing) {
            return whenMissing;
        } catch (RestClientException failure) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No pudimos consultar los locales. Intenta más tarde.");
        }
    }
}
