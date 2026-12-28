package com.app.notificationservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MailRequest(
        @NotNull Kind kind,
        @NotBlank @Email @Size(max = 254) String to,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 500) String value,
        @Size(max = 500) @Pattern(regexp = "https?://.+") String link) {

    public enum Kind {
        ACCESS_CODE, CONFIRMATION, INVITATION, RECOVERY
    }
}
