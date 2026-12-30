package com.app.orderservice.dto;

import com.app.orderservice.model.Item;
import com.app.orderservice.model.OrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Lo que se intercambia con DeliveryService. El código de entrega nunca sale por aquí. */
public final class CourierViews {

    private CourierViews() {
    }

    public record Search(@NotNull List<Long> marketIds) {
    }

    public record Take(@NotNull Long courierId, @NotNull List<Long> marketIds) {
    }

    public record Courier(@NotNull Long courierId) {
    }

    public record Code(@NotNull Long courierId,
            @NotNull @Pattern(regexp = "[0-9]{4}", message = "El código tiene 4 dígitos.") String code) {
    }

    /** Sin dirección: antes de tomar el pedido no se muestra. */
    public record Available(long orderId, long marketId, BigDecimal deliveryFee, int stallCount, Instant createdAt) {
    }

    public record Delivery(long orderId, long marketId, OrderStatus status, String address, BigDecimal deliveryFee,
            BigDecimal total, List<Stop> stops, Double latitude, Double longitude, boolean prepaid) {
    }

    /** amount es lo que el repartidor paga en ese local; si prepaid, no paga ni cobra nada. */
    public record Stop(long stallId, BigDecimal amount, List<Item> items) {
    }

    public record Tracking(long clientId, Long courierId, OrderStatus status) {
    }
}
