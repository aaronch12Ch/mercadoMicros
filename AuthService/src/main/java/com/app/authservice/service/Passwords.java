package com.app.authservice.service;

import com.app.authservice.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.http.HttpStatus;

public final class Passwords {

    private static final SecureRandom random = new SecureRandom();

    private Passwords() {
    }

    /**
     * @param email correo.
     * @return sin espacios y en minúsculas.
     */
    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * Lanza un error si la contraseña no cumple el largo.
     * BCrypt solo mira los primeros 72 bytes, por eso el límite se mide en bytes.
     * @param password contraseña.
     */
    public static void check(String password) {
        if (password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La contraseña debe tener entre 12 y 72 caracteres.");
        }
    }

    /** @return un código aleatorio largo. */
    static String randomToken() {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** @return un código de 6 dígitos. */
    static String randomCode() {
        return String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
    }

    /**
     * @param value texto.
     * @return su huella SHA-256.
     */
    static String fingerprint(String value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * @param email correo.
     * @return el correo tapado para los registros.
     */
    static String mask(String email) {
        int at = email.indexOf('@');
        return at < 1 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
