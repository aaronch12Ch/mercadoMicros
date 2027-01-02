package com.app.mediaservice.exception;

import java.util.LinkedHashMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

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
        return ResponseEntity.status(error.status())
                .body(ProblemDetail.forStatusAndDetail(error.status(), error.getMessage()));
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

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail handle(MaxUploadSizeExceededException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "La imagen pasa de 5 MB.");
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ProblemDetail handle(DuplicateKeyException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Ya existe un registro con esos datos.");
    }

    // Llaves foráneas: borrar algo que se usa o apuntar a algo que no existe.
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handle(DataIntegrityViolationException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "No se puede: depende de otro registro que no existe o que aún lo usa.");
    }

    /**
     * @param error fallo de la base o de Redis.
     * @return respuesta 503.
     */
    @ExceptionHandler(DataAccessException.class)
    ProblemDetail handle(DataAccessException error) {
        var correlationId = UUID.randomUUID().toString();
        log.error("correlationId={} error={}", correlationId, error.getClass().getName());
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "El servicio no está disponible. Intenta más tarde.");
        problem.setProperty("correlationId", correlationId);
        return problem;
    }
}
