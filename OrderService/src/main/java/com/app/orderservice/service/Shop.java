package com.app.orderservice.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Lo que se le pregunta a catálogo y mercados. */
public interface Shop {

    record Offer(long id, long stallId, String productName, String unit, String quality, BigDecimal price,
            boolean available) {
    }

    record Stall(long id, boolean open) {
    }

    record Market(BigDecimal deliveryFee, List<Stall> stalls) {
    }

    Optional<Market> market(long marketId);

    /** Solo devuelve las ofertas que existen. */
    List<Offer> offers(List<Long> ids);

    Optional<Long> stallOf(long userId);
}
