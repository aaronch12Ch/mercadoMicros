package com.app.orderservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.orderservice.service.Breaker;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class BreakerTest {

    @Test
    void stopsCallingAServiceThatKeepsFailingWithoutAffectingOthers() {
        var breaker = new Breaker();
        var attempts = new AtomicInteger();
        var client = RestClient.builder()
                .requestInterceptor(breaker)
                .requestInterceptor((request, body, execution) -> {
                    attempts.incrementAndGet();
                    throw new ConnectException("caído");
                })
                .build();
        for (int call = 0; call < 8; call++) {
            assertThatThrownBy(() -> client.get().uri(URI.create("http://market.test/x")).retrieve().toBodilessEntity())
                    .isInstanceOf(ResourceAccessException.class);
        }
        assertThat(attempts.get()).isEqualTo(5);
        assertThatThrownBy(() -> client.method(HttpMethod.GET).uri(URI.create("http://catalog.test/x")).retrieve()
                .toBodilessEntity()).hasRootCauseInstanceOf(IOException.class);
        assertThat(attempts.get()).isEqualTo(6);
    }
}
