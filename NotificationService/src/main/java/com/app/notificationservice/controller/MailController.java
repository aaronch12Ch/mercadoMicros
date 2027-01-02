package com.app.notificationservice.controller;

import com.app.notificationservice.dto.MailRequest;
import com.app.notificationservice.service.MailSender;
import com.app.notificationservice.service.MessageBuilder;
import com.app.notificationservice.service.RejectedRecipientException;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MailController {

    private static final Logger log = LoggerFactory.getLogger(MailController.class);

    private final MailSender sender;

    MailController(MailSender sender) {
        this.sender = sender;
    }

    /**
     * Envía un correo pedido por otro servicio.
     * @param request tipo, destinatario y datos.
     * @return 204 si salió, 422 si rechazan la dirección, 503 si falla el envío.
     */
    @PostMapping("/internal/mail")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<Void> send(@Valid @RequestBody MailRequest request) {
        var message = MessageBuilder.build(request);
        try {
            sender.send(request.to(), message.subject(), message.html());
        } catch (RejectedRecipientException rejected) {
            // Un 4xx: AuthService no lo cuenta como caída del correo y no corta los envíos de los demás.
            log.warn("event=mail_rejected kind={}", request.kind());
            return ResponseEntity.unprocessableEntity().build();
        } catch (RuntimeException failure) {
            // Sin el mensaje de la excepción: puede traer el correo o el código.
            log.error("event=mail_failed kind={} error={} cause={}", request.kind(),
                    failure.getClass().getName(), rootCause(failure).getClass().getName());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * @param failure error.
     * @return la causa original.
     */
    private static Throwable rootCause(Throwable failure) {
        var cause = failure;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }
}
