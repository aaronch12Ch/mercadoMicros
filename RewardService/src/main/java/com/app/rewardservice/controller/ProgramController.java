package com.app.rewardservice.controller;

import com.app.rewardservice.dto.Requests;
import com.app.rewardservice.dto.Responses;
import com.app.rewardservice.service.ProgramService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stalls/{stallId}")
public class ProgramController {

    private final ProgramService programs;

    ProgramController(ProgramService programs) {
        this.programs = programs;
    }

    /**
     * @param stallId local.
     * @return sus reglas y premios.
     */
    @GetMapping("/reward-program")
    Responses.Program get(@PathVariable long stallId) {
        return programs.get(stallId);
    }

    /**
     * @param stallId local.
     * @param request pesos por punto y si está activo.
     * @param user quién lo hace.
     * @return el programa.
     */
    @PutMapping("/reward-program")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    Responses.Program save(@PathVariable long stallId, @Valid @RequestBody Requests.Program request,
            Authentication user) {
        return programs.save(actor(user), stallId, request);
    }

    /**
     * @param stallId local.
     * @param request premio.
     * @param user quién lo hace.
     * @return el programa.
     */
    @PostMapping("/rewards")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    @ResponseStatus(HttpStatus.CREATED)
    Responses.Program add(@PathVariable long stallId, @Valid @RequestBody Requests.Reward request,
            Authentication user) {
        return programs.add(actor(user), stallId, request);
    }

    /**
     * @param stallId local.
     * @param rewardId premio.
     * @param request datos nuevos.
     * @param user quién lo hace.
     * @return el programa.
     */
    @PutMapping("/rewards/{rewardId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    Responses.Program change(@PathVariable long stallId, @PathVariable long rewardId,
            @Valid @RequestBody Requests.Reward request, Authentication user) {
        return programs.change(actor(user), stallId, rewardId, request);
    }

    /**
     * @param user autenticación.
     * @return quién actúa y si es administrador.
     */
    private static ProgramService.Actor actor(Authentication user) {
        var token = (Jwt) user.getPrincipal();
        boolean administrator = user.getAuthorities().stream()
                .anyMatch(role -> "ROLE_ADMIN".equals(role.getAuthority()));
        return new ProgramService.Actor(Long.parseLong(token.getSubject()), administrator);
    }
}
