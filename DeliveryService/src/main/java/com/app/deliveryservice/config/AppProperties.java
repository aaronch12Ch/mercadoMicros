package com.app.deliveryservice.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app")
public record AppProperties(
        @NotBlank String authUrl,
        @NotBlank String issuer,
        @NotBlank String audience,
        @NotBlank String serviceSecret,
        @NotBlank String orderUrl,
        @NotBlank String marketUrl) {
}
