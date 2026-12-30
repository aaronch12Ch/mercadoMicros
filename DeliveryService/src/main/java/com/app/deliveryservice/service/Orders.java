package com.app.deliveryservice.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Lo que se le pide a OrderService, que decide quién lleva cada pedido. */
public interface Orders {

    record Available(long orderId, long marketId, BigDecimal deliveryFee, int stallCount) {
    }

    record Delivery(long orderId, long marketId, String status, String address, BigDecimal deliveryFee,
            BigDecimal total, List<Stop> stops, Double latitude, Double longitude, Boolean prepaid) {
    }

    record Stop(long stallId, BigDecimal amount, List<Item> items) {
    }

    record Item(String productName, String quality, String unit, BigDecimal unitPrice, BigDecimal quantity) {
    }

    record Tracking(long clientId, Long courierId, String status) {
    }

    List<Available> available(List<Long> marketIds);

    Optional<Delivery> current(long courierId);

    Delivery take(long orderId, long courierId, List<Long> marketIds);

    void release(long orderId, long courierId);

    Delivery pickUp(long orderId, long courierId);

    Delivery complete(long orderId, long courierId, String code);

    Tracking tracking(long orderId);
}
