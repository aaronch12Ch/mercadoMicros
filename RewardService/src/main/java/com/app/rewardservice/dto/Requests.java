package com.app.rewardservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public final class Requests {

    private Requests() {
    }

    public record Program(
            @NotNull(message = "Indica cuántos pesos dan un punto.") @DecimalMin("1") @Digits(integer = 6, fraction = 2)
            BigDecimal pesosPerPoint,
            @NotNull Boolean active) {
    }

    public record Reward(
            @NotBlank(message = "Escribe el nombre.") @Size(max = 120) String name,
            @NotNull @Min(1) @Max(1_000_000) Integer pointsCost,
            @NotNull @DecimalMin("0.01") @Digits(integer = 6, fraction = 2) BigDecimal discount,
            Boolean active) {
    }

    public record Redemption(@NotNull Long orderId, @NotNull Long clientId, @NotNull Long rewardId,
            @NotEmpty List<@Valid @NotNull StallAmount> stalls) {
    }

    public record StallAmount(@NotNull Long stallId, @NotNull BigDecimal amount) {
    }
}
