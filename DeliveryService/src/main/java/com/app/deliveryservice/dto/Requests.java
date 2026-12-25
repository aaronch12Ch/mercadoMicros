package com.app.deliveryservice.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public final class Requests {

    private Requests() {
    }

    public record Availability(@NotNull(message = "Indica si estás disponible.") Boolean available, Long zoneId) {
    }

    public record Code(
            @NotNull(message = "Escribe el código.")
            @Pattern(regexp = "[0-9]{4}", message = "El código tiene 4 dígitos.") String code) {
    }

    public record Location(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {
    }
}
