package com.app.orderservice.service;

import com.app.orderservice.config.AppProperties;
import com.app.orderservice.exception.ApiException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpRewards implements Rewards {

    private final RestClient client;

    HttpRewards(AppProperties properties) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().requestFactory(factory)
                .baseUrl(properties.rewardUrl())
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", properties.serviceSecret())
                .build();
    }

    /**
     * Pide a RewardService gastar puntos.
     * @param orderId pedido.
     * @param clientId cliente.
     * @param rewardId premio.
     * @param stallAmounts compra por local.
     * @return el local y el descuento.
     */
    @Override
    public Redemption redeem(long orderId, long clientId, long rewardId, Map<Long, BigDecimal> stallAmounts) {
        var stalls = stallAmounts.entrySet().stream()
                .map(entry -> Map.of("stallId", entry.getKey(), "amount", entry.getValue()))
                .toList();
        try {
            return client.post().uri("/internal/redemptions")
                    .body(Map.of("orderId", orderId, "clientId", clientId, "rewardId", rewardId, "stalls", stalls))
                    .retrieve().body(Redemption.class);
        } catch (HttpClientErrorException.Conflict refused) {
            var problem = refused.getResponseBodyAs(ProblemDetail.class);
            throw new ApiException(HttpStatus.CONFLICT, problem == null || problem.getDetail() == null
                    ? "No se pudo usar el premio." : problem.getDetail());
        } catch (RestClientException failure) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Ahora no se pueden usar puntos. Pide sin premio o intenta más tarde.");
        }
    }
}
