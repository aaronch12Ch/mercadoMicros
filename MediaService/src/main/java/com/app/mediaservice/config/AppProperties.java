package com.app.mediaservice.config;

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
        @NotBlank String catalogUrl,
        @NotBlank String marketUrl,
        @NotBlank String mediaBaseUrl,
        @NotBlank String bucket,
        @NotBlank String region,
        String s3Endpoint) {
}
