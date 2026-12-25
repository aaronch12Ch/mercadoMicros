package com.app.authservice.service;

public interface Notifier {

    enum Kind {
        ACCESS_CODE, CONFIRMATION, INVITATION, RECOVERY
    }

    void send(Kind kind, String email, String name, String value);
}
