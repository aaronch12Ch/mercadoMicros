package com.app.catalogservice.dto;

import com.app.catalogservice.model.Quality;
import com.app.catalogservice.model.Unit;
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

    public record Category(@NotBlank(message = "Escribe el nombre.") @Size(max = 80) String name) {
    }

    public record Product(
            @NotNull(message = "Elige una categoría.") Long categoryId,
            @NotBlank(message = "Escribe el nombre.") @Size(max = 120) String name,
            @NotNull(message = "Elige la unidad.") Unit unit,
            @Size(max = 255) @Pattern(regexp = "https?://.+", message = "Debe empezar con http:// o https://.")
            String imageUrl) {
    }

    public record Offer(
            @NotNull(message = "Elige un producto.") Long productId,
            @NotNull(message = "Elige la calidad.") Quality quality,
            @NotNull(message = "Escribe el precio.")
            @DecimalMin(value = "0.01", message = "Debe ser mayor que cero.")
            @Digits(integer = 8, fraction = 2, message = "Usa como máximo dos decimales.") BigDecimal price,
            Boolean available) {
    }

    public record OfferChange(
            @NotNull(message = "Escribe el precio.")
            @DecimalMin(value = "0.01", message = "Debe ser mayor que cero.")
            @Digits(integer = 8, fraction = 2, message = "Usa como máximo dos decimales.") BigDecimal price,
            @NotNull Boolean available,
            @NotNull Long version) {
    }
}
