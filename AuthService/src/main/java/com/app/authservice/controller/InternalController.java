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

/** Solo para otros servicios: no devuelve datos personales. */
@RestController
public class InternalController {

    private final AccountRepository accounts;

    InternalController(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/internal/users/{id}")
    @PreAuthorize("hasRole('SERVICE')")
    Map<String, List<String>> roles(@PathVariable long id) {
        var account = accounts.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "La cuenta no existe."));
        return Map.of("roles", account.roles().stream().map(Role::name).toList());
    }
}
