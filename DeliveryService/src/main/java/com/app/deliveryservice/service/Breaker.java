package com.app.deliveryservice.service;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Si un servicio viene fallando, se deja de llamarlo un momento en vez de hacer esperar a todos. Lleva la cuenta
 * por destino. No reintenta: repetir podría duplicar algo.
 */
public class Breaker implements ClientHttpRequestInterceptor {

    private final CircuitBreakerRegistry breakers = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(10))
            .permittedNumberOfCallsInHalfOpenState(2)
            .build());

    /**
     * Corta las llamadas a un servicio que viene fallando, sin reintentar.
     * @param request petición saliente.
     * @param body cuerpo.
     * @param execution la llamada real.
     * @return la respuesta del otro servicio; lanza un error si el circuito está abierto o no contesta.
     */
    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        var breaker = breakers.circuitBreaker(request.getURI().getAuthority());
        if (!breaker.tryAcquirePermission()) {
            throw new IOException("Circuito abierto");
        }
        long start = System.nanoTime();
        try {
            var response = execution.execute(request, body);
            // Un 4xx es una respuesta correcta del otro servicio; solo cuentan los 5xx y no contestar.
            if (response.getStatusCode().is5xxServerError()) {
                breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, new IOException("5xx"));
            } else {
                breaker.onSuccess(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            }
            return response;
        } catch (IOException | RuntimeException failure) {
            breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, failure);
            throw failure;
        }
    }
}
