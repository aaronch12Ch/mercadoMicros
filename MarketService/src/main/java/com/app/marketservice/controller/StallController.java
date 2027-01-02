package com.app.marketservice.controller;

import com.app.marketservice.dto.Requests;
import com.app.marketservice.model.Stall;
import com.app.marketservice.repository.StallRepository;
import com.app.marketservice.service.StallService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stalls")
public class StallController {

    private final StallService stalls;
    private final StallRepository stallData;

    StallController(StallService stalls, StallRepository stallData) {
        this.stallData = stallData;
        this.stalls = stalls;
    }

    /**
     * @param marketId mercado, o null.
     * @param page número de página.
     * @param user quién pregunta; el administrador ve también los no autorizados.
     * @return los locales.
     */
    @GetMapping
    List<Stall> list(@RequestParam(required = false) Long marketId, @RequestParam(defaultValue = "0") int page,
            Authentication user) {
        return stallData.stalls(marketId, page, isAdministrator(user));
    }

    /**
     * @param token trabajador.
     * @return su local.
     */
    @GetMapping("/mine")
    @PreAuthorize("hasRole('WORKER')")
    Stall mine(@AuthenticationPrincipal Jwt token) {
        return stalls.mine(Long.parseLong(token.getSubject()));
    }

    /**
     * @param id local.
     * @return el local.
     */
    @GetMapping("/{id}")
    Stall find(@PathVariable long id) {
        return stalls.find(id);
    }

    /**
     * @param request datos.
     * @return el local creado.
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Stall create(@Valid @RequestBody Requests.Stall request) {
        return stalls.create(request);
    }

    /**
     * @param id local.
     * @param request datos nuevos.
     * @return el local actualizado.
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    Stall update(@PathVariable long id, @Valid @RequestBody Requests.Stall request) {
        return stalls.update(id, request);
    }

    /** @param id local que se borra. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id) {
        stalls.delete(id);
    }

    /**
     * Abre o cierra un local.
     * @param id local.
     * @param request abierto o cerrado.
     * @param token quién lo hace.
     * @param authentication sus roles.
     */
    @PutMapping("/{id}/open")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setOpen(@PathVariable long id, @Valid @RequestBody Requests.Open request,
            @AuthenticationPrincipal Jwt token, Authentication authentication) {
        stalls.setOpen(id, request.open(), Long.parseLong(token.getSubject()), isAdministrator(authentication));
    }

    /**
     * Se llama cuando ya se subió la carta firmada del local.
     * @param id local.
     */
    @PutMapping("/{id}/authorization")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void authorize(@PathVariable long id) {
        stalls.authorize(id);
    }

    /**
     * @param user autenticación, o null.
     * @return true si es administrador.
     */
    private static boolean isAdministrator(Authentication user) {
        return user != null && user.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    /**
     * @param id local.
     * @return los ids de quienes lo atienden.
     */
    @GetMapping("/{id}/members")
    @PreAuthorize("hasRole('ADMIN')")
    List<Long> members(@PathVariable long id) {
        return stalls.members(id);
    }

    /**
     * @param id local.
     * @param request trabajador.
     */
    @PostMapping("/{id}/members")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addMember(@PathVariable long id, @Valid @RequestBody Requests.Member request) {
        stalls.addMember(id, request.userId());
    }

    /**
     * @param id local.
     * @param userId trabajador.
     */
    @DeleteMapping("/{id}/members/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable long id, @PathVariable long userId) {
        stalls.removeMember(id, userId);
    }
}
