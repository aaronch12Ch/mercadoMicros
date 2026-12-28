package com.app.marketservice.model;

import java.math.BigDecimal;

/** Lo que hace falta para cobrar un envío desde un mercado. */
public record Delivery(BigDecimal deliveryFee, BigDecimal includedKm, BigDecimal feePerKm, Double latitude,
        Double longitude) {
}
