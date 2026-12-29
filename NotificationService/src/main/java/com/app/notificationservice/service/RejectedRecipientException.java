package com.app.notificationservice.service;

/** El proveedor no acepta esa dirección: el servicio de correo sigue funcionando. */
public class RejectedRecipientException extends RuntimeException {

    public RejectedRecipientException(Throwable cause) {
        super(cause);
    }
}
