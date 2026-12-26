package com.app.orderservice.model;

import java.time.Instant;

public record Assignment(long orderId, long clientId, Long courierId, OrderStatus status, long marketId,
        boolean decisionPending, String deliveryCode, int codeAttempts, Instant codeBlockedUntil) {
}
