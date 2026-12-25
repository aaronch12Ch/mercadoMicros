package com.app.deliveryservice.service;

import com.app.deliveryservice.exception.ApiException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

final class InternalClient {

    private InternalClient() {
    }

    static RestClient create(String url, String secret) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory).baseUrl(url)
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", secret).build();
    }

    /** Las reglas que rechaza el otro servicio llegan igual al repartidor; lo demás es un 503. */
    static <T> T ask(Supplier<T> call) {
        try {
            return call.get();
        } catch (HttpClientErrorException refused) {
            int status = refused.getStatusCode().value();
            if (status == 404 || status == 409 || status == 429) {
                var problem = refused.getResponseBodyAs(ProblemDetail.class);
                var detail = problem == null || problem.getDetail() == null ? "No existe." : problem.getDetail();
                throw new ApiException(HttpStatus.valueOf(status), detail);
            }
            throw unavailable();
        } catch (RestClientException failure) {
            throw unavailable();
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "No pudimos consultar el pedido. Intenta más tarde.");
    }
}
