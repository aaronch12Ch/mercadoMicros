package com.app.orderservice.model;

import java.math.BigDecimal;
import java.time.Instant;

public record Order(long id, long clientId, long marketId, OrderStatus status, String deliveryAddress,
        String deliveryCode, BigDecimal deliveryFee, BigDecimal discount, BigDecimal total, String cancelReason,
        boolean decisionPending, Instant createdAt, Long discountStallId, Double deliveryLatitude,
        Double deliveryLongitude) {
}
