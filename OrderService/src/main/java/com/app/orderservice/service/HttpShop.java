package com.app.orderservice.service;

import com.app.orderservice.config.AppProperties;
import com.app.orderservice.exception.ApiException;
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
public class HttpShop implements Shop {

    private final RestClient catalog;
    private final RestClient markets;

    HttpShop(AppProperties properties) {
        catalog = client(properties.catalogUrl(), properties.serviceSecret());
        markets = client(properties.marketUrl(), properties.serviceSecret());
    }

    private record Member(long stallId) {
    }

    /**
     * @param marketId mercado.
     * @return sus datos para pedir, si existe.
     */
    @Override
    public Optional<Market> market(long marketId) {
        return ask(() -> Optional.of(markets.get().uri("/internal/markets/{id}/ordering", marketId)
                .retrieve().body(Market.class)), Optional.empty());
    }

    /**
     * @param ids productos de local.
     * @return los que existen en el catálogo.
     */
    @Override
    public List<Offer> offers(List<Long> ids) {
        return ask(() -> catalog.post().uri("/internal/offers").body(ids)
                .retrieve().body(new ParameterizedTypeReference<List<Offer>>() { }), List.of());
    }

    /**
     * @param userId trabajador.
     * @return su local, si tiene.
     */
    @Override
    public Optional<Long> stallOf(long userId) {
        return ask(() -> Optional.of(markets.get().uri("/internal/members/{id}", userId)
                .retrieve().body(Member.class).stallId()), Optional.empty());
    }

    /**
     * @param url servicio.
     * @param secret secreto entre servicios.
     * @return el cliente HTTP.
     */
    private static RestClient client(String url, String secret) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory).baseUrl(url)
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", secret).build();
    }

    /**
     * Ante la duda no se crea ni se cambia nada.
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
                    "No pudimos consultar el mercado. Intenta más tarde.");
        }
    }
}
