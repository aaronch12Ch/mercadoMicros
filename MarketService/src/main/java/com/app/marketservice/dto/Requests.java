package com.app.marketservice.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public final class Requests {

    private Requests() {
    }

    public record Zone(
            @NotBlank(message = "Escribe el nombre.") @Size(max = 100) String name,
            @NotNull(message = "Escribe el costo de envío.")
            @DecimalMin(value = "0", message = "No puede ser negativo.")
            @Digits(integer = 8, fraction = 2, message = "Usa como máximo dos decimales.") BigDecimal deliveryFee,
            @DecimalMin(value = "0", message = "No puede ser negativo.")
            @Digits(integer = 3, fraction = 2, message = "Máximo 999 kilómetros.") BigDecimal includedKm,
            @DecimalMin(value = "0", message = "No puede ser negativo.")
            @Digits(integer = 8, fraction = 2, message = "Usa como máximo dos decimales.") BigDecimal feePerKm) {
    }

    public record Market(
            @NotNull(message = "Elige una zona.") Long zoneId,
            @NotBlank(message = "Escribe el nombre.") @Size(max = 150) String name,
            @NotBlank(message = "Escribe la dirección.") @Size(max = 255) String address,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude,
            // Sin la lista se conservan las fotos que ya había.
            @Size(max = 5, message = "Máximo 5 fotos por mercado.")
            List<@NotNull @Size(max = 255) @Pattern(regexp = "https?://.+", message = "Debe empezar con http:// o https://.")
                    String> photos) {

        @AssertTrue(message = "La ubicación del mercado está incompleta.")
        public boolean isLocationComplete() {
            return (latitude == null) == (longitude == null);
        }
    }

    public record Stall(
            @NotNull(message = "Elige un mercado.") Long marketId,
            @NotBlank(message = "Escribe el nombre.") @Size(max = 150) String name,
            @NotBlank(message = "Escribe el número de puesto.") @Size(max = 20) String number,
            @Size(max = 255) @Pattern(regexp = "https?://.+", message = "Debe empezar con http:// o https://.")
            String imageUrl,
            @Size(max = 255) @Pattern(regexp = "https?://.+", message = "Debe empezar con http:// o https://.")
            String imageUrl2,
            Long version) {
    }

    public record Open(@NotNull Boolean open) {
    }

    public record Member(@NotNull(message = "Elige un trabajador.") Long userId) {
    }
}
