package com.app.marketservice.model;

import java.math.BigDecimal;

public record Zone(long id, String name, BigDecimal deliveryFee, BigDecimal includedKm, BigDecimal feePerKm) {
}
