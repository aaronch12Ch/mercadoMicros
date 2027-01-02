package com.app.authservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public final class Responses {

    private Responses() {
    }

    public record Message(String message) {
    }

    public record User(long id, String name, String email, String phone, List<String> roles, boolean enabled,
            boolean invitationPending, boolean main) {
    }

    /** Respuesta al entrar: falta el código, o la sesión ya abierta, o hay que quitar un teléfono. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Access(String challengeId, String token, Instant expiresAt, Long expiresInSeconds,
            Integer renewalsLeft, List<String> roles, String deviceToken, List<Device> devices) {

        /**
         * @param challengeId reto del código.
         * @return respuesta que pide el código.
         */
        public static Access challenge(String challengeId) {
            return new Access(challengeId, null, null, null, null, null, null, null);
        }

        /**
         * @param session sesión abierta.
         * @param deviceToken llave del teléfono, o null.
         * @return respuesta con la sesión.
         */
        public static Access open(Session session, String deviceToken) {
            return new Access(null, session.token(), session.expiresAt(), session.expiresInSeconds(),
                    session.renewalsLeft(), session.roles(), deviceToken, null);
        }

        /**
         * @param devices teléfonos registrados.
         * @return respuesta que pide quitar uno.
         */
        public static Access full(List<Device> devices) {
            return new Access(null, null, null, null, null, null, null, devices);
        }
    }

    public record Device(long id, String name, Instant lastUsedAt, boolean current) {
    }

    public record Session(String token, Instant expiresAt, long expiresInSeconds, int renewalsLeft,
            List<String> roles) {
    }
}
