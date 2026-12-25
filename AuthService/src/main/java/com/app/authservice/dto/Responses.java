package com.app.authservice.dto;

import java.time.Instant;
import java.util.List;

public final class Responses {

    private Responses() {
    }

    public record Message(String message) {
    }

    public record Challenge(String challengeId) {
    }

    public record Session(String token, Instant expiresAt, long expiresInSeconds, int renewalsLeft,
            List<String> roles) {
    }
}
