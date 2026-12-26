package com.app.authservice.model;

public enum Role {
    ADMIN(1), WORKER(2), COURIER(3), CLIENT(4);

    private final int id;

    Role(int id) {
        this.id = id;
    }

    public int id() {
        return id;
    }
}
