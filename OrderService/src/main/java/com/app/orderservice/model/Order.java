package com.app.orderservice.model;

import java.math.BigDecimal;
import java.time.Instant;

public record Order(long id, long clientId, long marketId, OrderStatus status, String deliveryAddress,
        String deliveryCode, BigDecimal deliveryFee, BigDecimal discount, BigDecimal total, String cancelReason,
        boolean decisionPending, Instant createdAt, Long discountStallId, Double deliveryLatitude,
        Double deliveryLongitude, PaymentMethod paymentMethod, Instant paymentReportedAt, Instant paidAt,
        BigDecimal paidAmount) {

    /**
     * Un pedido por transferencia no llega a los locales mientras no se confirme el pago.
     * @return true si es por transferencia y aún no se confirma el pago.
     */
    public boolean awaitingPayment() {
        return paymentMethod == PaymentMethod.TRANSFER && paidAt == null;
    }
}
