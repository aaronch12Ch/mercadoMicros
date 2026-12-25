package com.app.marketservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public final class Requests {

    private Requests() {
    }

    public record Zone(
            @NotBlank(message = "Escribe el nombre.") @Size(max = 100) String name,
            @NotNull(message = "Escribe el costo de envío.")
            @DecimalMin(value = "0", message = "No puede ser negativo.")
            @Digits(integer = 8, fraction = 2, message = "Usa como máximo dos decimales.") BigDecimal deliveryFee) {
    }

    public record Market(
            @NotNull(message = "Elige una zona.") Long zoneId,
            @NotBlank(message = "Escribe el nombre.") @Size(max = 150) String name,
            @NotBlank(message = "Escribe la dirección.") @Size(max = 255) String address) {
    }

    public record Stall(
            @NotNull(message = "Elige un mercado.") Long marketId,
            @NotBlank(message = "Escribe el nombre.") @Size(max = 150) String name,
            @NotBlank(message = "Escribe el número de puesto.") @Size(max = 20) String number,
            @Size(max = 255) @Pattern(regexp = "https?://.+", message = "Debe empezar con http:// o https://.")
            String imageUrl,
            Long version) {
    }

    public record Open(@NotNull Boolean open) {
    }

    public record Member(@NotNull(message = "Elige un trabajador.") Long userId) {
    }
}
