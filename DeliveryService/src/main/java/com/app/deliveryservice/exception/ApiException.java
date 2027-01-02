package com.app.deliveryservice.exception;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

    private final HttpStatus status;

    /**
     * Error con tiempo de espera antes de reintentar.
     * @param status código HTTP.
     * @param message mensaje para la persona.
     * @param retryAfter cuánto esperar, o null.
     */
    /**
     * Error que se le responde a quien hizo la petición.
     * @param status código HTTP.
     * @param message mensaje en español para la persona.
     */
    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    /** @return el código HTTP. */
    public HttpStatus status() {
        return status;
    }
}
