package com.app.orderservice.dto;

import com.app.orderservice.model.Item;
import com.app.orderservice.model.OrderStatus;
import com.app.orderservice.model.PartStatus;
import com.app.orderservice.model.PaymentMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class Responses {

    private Responses() {
    }

    /** deliveryCode solo lo recibe el cliente dueño del pedido. */
    public record Order(long id, long marketId, OrderStatus status, String deliveryAddress, String deliveryCode,
            BigDecimal deliveryFee, BigDecimal discount, BigDecimal total, String cancelReason,
            boolean decisionPending, Instant createdAt, List<Part> parts, Double deliveryLatitude,
            Double deliveryLongitude, PaymentMethod paymentMethod, boolean paymentReported, boolean paid,
            BigDecimal paidAmount) {
    }

    public record Part(long id, long stallId, PartStatus status, String rejectReason, List<Item> items) {
    }

    /** Lo que ve un local: su parte, sin datos del cliente. */
    public record StallOrder(long id, long orderId, PartStatus status, OrderStatus orderStatus, Instant createdAt,
            List<Item> items, PaymentMethod paymentMethod) {
    }
}
