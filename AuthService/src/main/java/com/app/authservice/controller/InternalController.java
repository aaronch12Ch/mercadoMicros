package com.app.authservice.controller;

import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Role;
import com.app.authservice.repository.AccountRepository;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Solo para otros servicios. */
@RestController
public class InternalController {

    private final AccountRepository accounts;

    InternalController(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /**
     * Solo AuditService lo usa, para dejar escrito quién hizo cada cambio.
     * @param id id del usuario.
     * @return su nombre y correo.
     */
    @GetMapping("/internal/users/{id}/author")
    @PreAuthorize("hasRole('SERVICE')")
    Map<String, String> author(@PathVariable long id) {
        var account = accounts.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "La cuenta no existe."));
        return Map.of("name", account.name(), "email", account.email());
    }

    /**
     * @param id id del usuario.
     * @return sus roles.
     */
    @GetMapping("/internal/users/{id}")
    @PreAuthorize("hasRole('SERVICE')")
    Map<String, List<String>> roles(@PathVariable long id) {
        var account = accounts.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "La cuenta no existe."));
        return Map.of("roles", account.roles().stream().map(Role::name).toList());
    }
}
