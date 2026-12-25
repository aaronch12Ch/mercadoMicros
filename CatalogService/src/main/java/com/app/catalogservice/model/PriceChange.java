package com.app.catalogservice.model;

import java.math.BigDecimal;
import java.time.Instant;

public record PriceChange(String eventId, long stallId, long productId, Quality quality, BigDecimal oldPrice,
        BigDecimal newPrice, long authorId, Instant occurredAt) {
}
