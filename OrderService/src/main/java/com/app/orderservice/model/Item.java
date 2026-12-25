package com.app.orderservice.model;

import java.math.BigDecimal;

/** Copia de lo comprado: un cambio de precio posterior no la altera. */
public record Item(long stallProductId, String productName, String quality, String unit, BigDecimal unitPrice,
        BigDecimal quantity) {
}
