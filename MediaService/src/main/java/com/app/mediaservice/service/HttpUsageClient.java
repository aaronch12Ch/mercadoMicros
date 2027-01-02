package com.app.mediaservice.service;

import com.app.mediaservice.config.AppProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class HttpUsageClient implements UsageClient {

    private final List<String> owners;
    private final RestClient client;

    HttpUsageClient(AppProperties properties) {
        owners = List.of(properties.catalogUrl(), properties.marketUrl());
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        client = RestClient.builder().requestFactory(factory)
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", properties.serviceSecret())
                .build();
    }

    /**
     * Pregunta a catálogo y mercados.
     * @param keys imágenes.
     * @return las que están en uso.
     */
    @Override
    public Set<String> used(List<String> keys) {
        var used = new HashSet<String>();
        for (var owner : owners) {
            used.addAll(client.post().uri(owner + "/internal/images/used").body(keys)
                    .retrieve().body(new ParameterizedTypeReference<List<String>>() { }));
        }
        return used;
    }
}
