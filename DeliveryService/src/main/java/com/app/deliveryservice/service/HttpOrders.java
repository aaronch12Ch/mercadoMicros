package com.app.deliveryservice.service;

import com.app.deliveryservice.config.AppProperties;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class HttpOrders implements Orders {

    private final RestClient orders;

    HttpOrders(AppProperties properties) {
        orders = InternalClient.create(properties.orderUrl(), properties.serviceSecret());
    }

    @Override
    public List<Available> available(List<Long> marketIds) {
        return InternalClient.ask(() -> orders.post().uri("/internal/orders/available")
                .body(Map.of("marketIds", marketIds))
                .retrieve().body(new ParameterizedTypeReference<List<Available>>() { }));
    }

    @Override
    public Optional<Delivery> current(long courierId) {
        return InternalClient.ask(() -> {
            try {
                return Optional.of(orders.get().uri("/internal/couriers/{id}/order", courierId)
                        .retrieve().body(Delivery.class));
            } catch (HttpClientErrorException.NotFound none) {
                return Optional.empty();
            }
        });
    }

    @Override
    public Delivery take(long orderId, long courierId, List<Long> marketIds) {
        return change(orderId, "take", Map.of("courierId", courierId, "marketIds", marketIds));
    }

    @Override
    public void release(long orderId, long courierId) {
        InternalClient.ask(() -> orders.post().uri("/internal/orders/{id}/release", orderId)
                .body(Map.of("courierId", courierId)).retrieve().toBodilessEntity());
    }

    @Override
    public Delivery pickUp(long orderId, long courierId) {
        return change(orderId, "pickup", Map.of("courierId", courierId));
    }

    @Override
    public Delivery complete(long orderId, long courierId, String code) {
        return change(orderId, "complete", Map.of("courierId", courierId, "code", code));
    }

    @Override
    public Tracking tracking(long orderId) {
        return InternalClient.ask(() -> orders.get().uri("/internal/orders/{id}/tracking", orderId)
                .retrieve().body(Tracking.class));
    }

    private Delivery change(long orderId, String action, Map<String, Object> body) {
        return InternalClient.ask(() -> orders.post().uri("/internal/orders/{id}/" + action, orderId)
                .body(body).retrieve().body(Delivery.class));
    }
}
