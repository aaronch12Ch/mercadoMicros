package com.app.authservice.controller;

import com.app.authservice.dto.Requests;
import com.app.authservice.dto.Responses;
import com.app.authservice.service.UserService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final UserService users;

    UserController(UserService users) {
        this.users = users;
    }

    /**
     * @param page número de página.
     * @return los usuarios.
     */
    @GetMapping
    List<Responses.User> list(@RequestParam(defaultValue = "0") int page) {
        return users.list(page);
    }

    /**
     * Invita a alguien del personal.
     * @param request nombre, correo y rol.
     * @return el usuario creado.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Responses.User invite(@Valid @RequestBody Requests.Invite request) {
        return users.invite(request);
    }

    /**
     * Reenvía la invitación.
     * @param id id del usuario.
     */
    @PostMapping("/{id}/invitation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resendInvitation(@PathVariable long id) {
        users.resendInvitation(id);
    }

    /**
     * Cambia el rol de un usuario.
     * @param id id del usuario.
     * @param request rol nuevo.
     * @param token quién lo hace.
     */
    @PutMapping("/{id}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeRole(@PathVariable long id, @Valid @RequestBody Requests.ChangeRole request,
            @AuthenticationPrincipal Jwt token) {
        users.changeRole(Long.parseLong(token.getSubject()), id, request.role());
    }

    /**
     * Desbloquea una cuenta.
     * @param id id del usuario.
     */
    @PutMapping("/{id}/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlock(@PathVariable long id) {
        users.unlock(id);
    }

    /**
     * Borra un usuario.
     * @param id id del usuario.
     * @param token quién lo hace.
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id, @AuthenticationPrincipal Jwt token) {
        users.delete(Long.parseLong(token.getSubject()), id);
    }
}
