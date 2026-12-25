package com.app.authservice.model;

import java.time.Instant;
import java.util.Set;

public record Account(long id, String name, String email, String passwordHash, boolean enabled, int accountVersion,
        Instant linkExpiresAt, Set<Role> roles) {
}
