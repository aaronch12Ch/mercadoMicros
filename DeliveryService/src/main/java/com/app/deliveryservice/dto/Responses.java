package com.app.deliveryservice.dto;

import java.math.BigDecimal;
import java.util.List;

public final class Responses {

    private Responses() {
    }

    public record Available(long orderId, String marketName, String marketAddress, int stallCount,
            BigDecimal deliveryFee) {
    }

    public record Current(long orderId, String status, String marketName, String marketAddress, String address,
            BigDecimal deliveryFee, BigDecimal total, List<Stop> stops, Double latitude, Double longitude,
            boolean prepaid) {
    }

    public record Stop(long stallId, String stallName, String stallNumber, BigDecimal amount, List<Item> items) {
    }

    public record Item(String productName, String quality, String unit, BigDecimal unitPrice, BigDecimal quantity) {
    }
}
