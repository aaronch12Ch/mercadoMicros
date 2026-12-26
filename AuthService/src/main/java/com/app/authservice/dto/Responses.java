package com.app.authservice.dto;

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

    public record Challenge(String challengeId) {
    }

    public record Session(String token, Instant expiresAt, long expiresInSeconds, int renewalsLeft,
            List<String> roles) {
    }
}
