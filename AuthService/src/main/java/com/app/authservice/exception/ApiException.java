package com.app.authservice.exception;

import java.time.Duration;
import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final Duration retryAfter;

    /**
     * Error que se le responde a quien hizo la petición.
     * @param status código HTTP.
     * @param message mensaje en español para la persona.
     */
    public ApiException(HttpStatus status, String message) {
        this(status, message, null);
    }

    /**
     * Error con tiempo de espera antes de reintentar.
     * @param status código HTTP.
     * @param message mensaje para la persona.
     * @param retryAfter cuánto esperar, o null.
     */
    public ApiException(HttpStatus status, String message, Duration retryAfter) {
        super(message);
        this.status = status;
        this.retryAfter = retryAfter;
    }

    /** @return el código HTTP. */
    public HttpStatus status() {
        return status;
    }

    /** @return cuánto esperar antes de reintentar, o null. */
    public Duration retryAfter() {
        return retryAfter;
    }
}
