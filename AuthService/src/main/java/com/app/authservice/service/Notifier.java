package com.app.authservice.service;

public interface Notifier {

    enum Kind {
        ACCESS_CODE, CONFIRMATION, INVITATION, RECOVERY
    }

    /**
     * Envía un correo.
     * @param kind tipo de correo.
     * @param email destinatario.
     * @param name nombre.
     * @param value código o enlace.
     */
    void send(Kind kind, String email, String name, String value);
}
