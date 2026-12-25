package com.app.authservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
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
            @NotBlank(message = "Escribe una contraseña.") String password) {
    }

    public record Activate(@NotBlank @Size(max = 100) String token) {
    }

    public record Login(
            @NotBlank(message = "Escribe tu correo.") @Size(max = 254) String email,
            @NotBlank(message = "Escribe tu contraseña.") @Size(max = 200) String password) {
    }

    public record Verify(
            @NotBlank @Size(max = 100) String challengeId,
            @NotBlank(message = "Escribe el código.") @Size(max = 6) String code) {
    }

    public record Resend(@NotBlank @Size(max = 100) String challengeId) {
    }
}
