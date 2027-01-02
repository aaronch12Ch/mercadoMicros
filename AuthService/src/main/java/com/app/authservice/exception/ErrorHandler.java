package com.app.authservice.exception;

import java.util.LinkedHashMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ErrorHandler.class);

    /**
     * Convierte un error propio en su respuesta.
     * @param error el error.
     * @return la respuesta con su código, mensaje y, si aplica, cuánto esperar.
     */
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handle(ApiException error) {
        var response = ResponseEntity.status(error.status());
        if (error.retryAfter() != null) {
            var seconds = Math.max(1, error.retryAfter().toSeconds());
            response.header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
        }
        return response.body(ProblemDetail.forStatusAndDetail(error.status(), error.getMessage()));
    }

    /**
     * @param error datos que no pasaron la validación.
     * @return respuesta 400 con el mensaje de cada campo.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handle(MethodArgumentNotValidException error) {
        var fields = new LinkedHashMap<String, String>();
        error.getBindingResult().getFieldErrors()
                .forEach(field -> fields.put(field.getField(), field.getDefaultMessage()));
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Revisa los datos.");
        problem.setProperty("errors", fields);
        return problem;
    }

    /**
     * @param error petición ilegible.
     * @return respuesta 400.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handle(HttpMessageNotReadableException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "La petición no se entiende.");
    }

    /**
     * Ante la duda se niega: sin Redis o sin base no se puede comprobar nada.
     * @param error fallo de la base o de Redis.
     * @return respuesta 503.
     */
    @ExceptionHandler(DataAccessException.class)
    ProblemDetail handle(DataAccessException error) {
        return unexpected(HttpStatus.SERVICE_UNAVAILABLE, "El servicio no está disponible. Intenta más tarde.", error);
    }

    /**
     * Registra el fallo con un identificador y responde sin detalles internos.
     * @param status código HTTP.
     * @param message mensaje para la persona.
     * @param error lo que falló.
     * @return la respuesta con el identificador para buscarlo en los registros.
     */
    private ProblemDetail unexpected(HttpStatus status, String message, Exception error) {
        var correlationId = UUID.randomUUID().toString();
        log.error("correlationId={} error={}", correlationId, error.getClass().getName());
        var problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setProperty("correlationId", correlationId);
        return problem;
    }
}
