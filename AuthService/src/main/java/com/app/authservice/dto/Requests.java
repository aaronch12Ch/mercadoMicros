package com.app.authservice.dto;

import com.app.authservice.model.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class Requests {

    private Requests() {
    }

    public record Register(
            @NotBlank(message = "Escribe tu nombre.") @Size(max = 120, message = "Máximo 120 caracteres.") String name,
            @NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.")
            @Size(max = 254, message = "Máximo 254 caracteres.") String email,
            @NotBlank(message = "Escribe tu teléfono.")
            @Pattern(regexp = "\\+?[0-9]{10,15}", message = "Escribe de 10 a 15 dígitos.") String phone,
            @NotBlank(message = "Escribe una contraseña.") String password,
            @NotBlank(message = "Acepta el aviso de privacidad y los términos.") @Size(max = 20)
            String acceptedTerms) {
    }

    public record Activate(@NotBlank @Size(max = 100) String token, @Size(max = 200) String password) {
    }

    public record Recover(@NotBlank(message = "Escribe tu correo.") @Size(max = 254) String email) {
    }

    public record ChangePassword(
            @NotBlank(message = "Escribe tu contraseña actual.") @Size(max = 200) String currentPassword,
            @NotBlank(message = "Escribe la contraseña nueva.") @Size(max = 200) String newPassword) {
    }

    public record Invite(
            @NotBlank(message = "Escribe el nombre.") @Size(max = 120, message = "Máximo 120 caracteres.") String name,
            @NotBlank(message = "Escribe el correo.") @Email(message = "El correo no es válido.")
            @Size(max = 254) String email,
            @NotNull(message = "Elige un rol.") Role role) {
    }

    public record ChangeRole(@NotNull(message = "Elige un rol.") Role role) {
    }

    public record Login(
            @NotBlank(message = "Escribe tu correo.") @Size(max = 254) String email,
            @NotBlank(message = "Escribe tu contraseña.") @Size(max = 200) String password,
            @Size(max = 100) String deviceToken,
            @Size(max = 100) String deviceId) {
    }

    public record Verify(
            @NotBlank @Size(max = 100) String challengeId,
            @NotBlank(message = "Escribe el código.") @Size(max = 6) String code,
            @Size(max = 100) String deviceToken,
            Long replaceDeviceId,
            @Size(max = 100) String deviceId) {
    }

    public record Resend(@NotBlank @Size(max = 100) String challengeId) {
    }
}
