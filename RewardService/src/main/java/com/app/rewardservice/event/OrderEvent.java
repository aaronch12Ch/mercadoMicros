package com.app.rewardservice.event;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record OrderEvent(UUID eventId, Type type, long orderId, long clientId, List<StallAmount> stalls) {

    public enum Type {
        DELIVERED, REDEMPTION_CANCELLED
    }

    public record StallAmount(long stallId, BigDecimal amount) {
    }
}
