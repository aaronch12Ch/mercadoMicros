package com.app.catalogservice.model;

import java.math.BigDecimal;

/** Lo que vende un local: producto, calidad y precio. */
public record Offer(long id, long stallId, long productId, String productName, long categoryId, Unit unit,
        String imageUrl, Quality quality, BigDecimal price, boolean available, long version) {
}
