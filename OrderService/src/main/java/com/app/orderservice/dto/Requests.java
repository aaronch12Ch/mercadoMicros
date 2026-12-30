package com.app.orderservice.dto;

import com.app.orderservice.model.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class Requests {

    private Requests() {
    }

    public record Order(
            @NotNull(message = "Falta el identificador del pedido.") UUID requestId,
            @NotNull(message = "Elige un mercado.") Long marketId,
            @NotBlank(message = "Escribe la dirección de entrega.") @Size(max = 520) String address,
            @NotEmpty(message = "El carrito está vacío.") @Size(max = 50, message = "Máximo 50 productos.")
            List<@Valid @NotNull Line> items,
            Long rewardId,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude,
            BigDecimal expectedDeliveryFee,
            PaymentMethod paymentMethod) {

        @AssertTrue(message = "El punto de entrega está incompleto.")
        public boolean isPointComplete() {
            return (latitude == null) == (longitude == null);
        }
    }

    /** expectedPrice es el que vio el cliente; el que se cobra sale del catálogo. */
    public record Line(
            @NotNull Long stallProductId,
            @NotNull @DecimalMin(value = "0.001", message = "La cantidad debe ser mayor que cero.")
            @DecimalMax(value = "999", message = "Máximo 999.")
            @Digits(integer = 3, fraction = 3, message = "Usa como máximo tres decimales.") BigDecimal quantity,
            @NotNull BigDecimal expectedPrice) {
    }

    public record Account(
            @NotBlank(message = "Escribe la CLABE.") String clabe,
            @NotBlank(message = "Escribe el banco.") @Size(max = 60) String bank,
            @NotBlank(message = "Escribe el titular.") @Size(max = 120) String holder) {
    }

    public record Amount(
            @NotNull(message = "Escribe el monto.") @DecimalMin("0") @DecimalMax("99999")
            @Digits(integer = 5, fraction = 2) BigDecimal amount) {
    }

    public record Reason(@NotBlank(message = "Escribe el motivo.") @Size(max = 255) String reason) {
    }
}
