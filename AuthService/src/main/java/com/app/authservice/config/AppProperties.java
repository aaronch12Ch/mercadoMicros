package com.app.authservice.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app")
public record AppProperties(
        String jwtPrivateKey,
        @NotBlank String issuer,
        @NotBlank String audience,
        @NotBlank String adminEmail,
        @NotBlank String adminInitialPassword,
        @NotBlank String webUrl,
        @NotBlank String notificationUrl,
        @NotBlank String serviceSecret,
        @NotBlank String gatewaySecret) {

    public AppProperties {
        // Los enlaces de los correos agregan su propia "/". Con dos, Android ya no los abre en la app.
        webUrl = webUrl == null ? null : webUrl.strip().replaceAll("/+$", "");
    }
}
