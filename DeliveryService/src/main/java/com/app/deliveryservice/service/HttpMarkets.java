package com.app.deliveryservice.service;

import com.app.deliveryservice.config.AppProperties;
import java.util.List;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class HttpMarkets implements Markets {

    private final RestClient markets;

    HttpMarkets(AppProperties properties) {
        markets = InternalClient.create(properties.marketUrl(), properties.serviceSecret());
    }

    /**
     * @param zoneId zona.
     * @return sus mercados; vacío si no existe.
     */
    @Override
    public Optional<List<Market>> inZone(long zoneId) {
        return InternalClient.ask(() -> {
            try {
                return Optional.of(markets.get().uri("/internal/zones/{id}/markets", zoneId)
                        .retrieve().body(new ParameterizedTypeReference<List<Market>>() { }));
            } catch (HttpClientErrorException.NotFound none) {
                return Optional.empty();
            }
        });
    }

    /**
     * @param marketId mercado.
     * @return el mercado, si existe.
     */
    @Override
    public Optional<Market> find(long marketId) {
        return InternalClient.ask(() -> {
            try {
                return Optional.of(markets.get().uri("/internal/markets/{id}/summary", marketId)
                        .retrieve().body(Market.class));
            } catch (HttpClientErrorException.NotFound none) {
                return Optional.empty();
            }
        });
    }
}
