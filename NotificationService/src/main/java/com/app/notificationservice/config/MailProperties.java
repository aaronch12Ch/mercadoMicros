package com.app.notificationservice.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app")
public record MailProperties(
        @NotBlank String serviceSecret,
        @NotBlank String mailMode,
        @NotBlank String mailFrom,
        String gmailClientId,
        String gmailClientSecret,
        String gmailRefreshToken) {
}
