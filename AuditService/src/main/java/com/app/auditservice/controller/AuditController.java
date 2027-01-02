package com.app.auditservice.controller;

import com.app.auditservice.model.Entry;
import com.app.auditservice.service.AuditService;
import java.time.Instant;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Solo lectura: nada puede cambiar el historial. */
@RestController
public class AuditController {

    private final AuditService audit;

    AuditController(AuditService audit) {
        this.audit = audit;
    }

    /**
     * @param entity tipo de registro, o null.
     * @param action acción, o null.
     * @param from desde cuándo, o null.
     * @param to hasta cuándo, o null.
     * @param page número de página.
     * @return las entradas del historial.
     */
    @GetMapping("/api/v1/audit")
    @PreAuthorize("hasRole('ADMIN')")
    List<Entry> find(@RequestParam(required = false) String entity, @RequestParam(required = false) String action,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page) {
        return audit.find(entity, action, from, to, page);
    }
}
