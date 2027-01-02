package com.app.authservice.controller;

import com.app.authservice.dto.Requests;
import com.app.authservice.dto.Responses;
import com.app.authservice.security.ClientAddress;
import com.app.authservice.service.DeviceService;
import com.app.authservice.service.LoginService;
import com.app.authservice.service.PasswordService;
import com.app.authservice.service.RegistrationService;
import com.app.authservice.service.SessionService;
import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final RegistrationService registration;
    private final LoginService logins;
    private final SessionService sessions;
    private final ClientAddress clientAddress;
    private final PasswordService passwords;
    private final DeviceService devices;

    AuthController(RegistrationService registration, LoginService logins, SessionService sessions,
            ClientAddress clientAddress, PasswordService passwords, DeviceService devices) {
        this.devices = devices;
        this.passwords = passwords;
        this.registration = registration;
        this.logins = logins;
        this.sessions = sessions;
        this.clientAddress = clientAddress;
    }

    /**
     * Registro de un cliente (POST /register).
     * @param request datos del formulario.
     * @param http petición, para saber la IP.
     * @return mensaje de que revise su correo.
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Responses.Message register(@Valid @RequestBody Requests.Register request, HttpServletRequest http) {
        registration.register(request, clientAddress.of(http));
        return new Responses.Message("Revisa tu correo para confirmar la cuenta.");
    }

    /**
     * Usa un enlace de correo (POST /activate).
     * @param request código del enlace y contraseña, si hace falta.
     */
    @PostMapping("/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void activate(@Valid @RequestBody Requests.Activate request) {
        registration.activate(request.token(), request.password());
    }

    /**
     * Pide recuperar la contraseña (POST /password/recover).
     * @param request correo.
     * @return el mismo mensaje exista o no la cuenta.
     */
    @PostMapping("/password/recover")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Responses.Message recover(@Valid @RequestBody Requests.Recover request) {
        passwords.recover(request.email());
        return new Responses.Message("Si la cuenta existe, te enviamos un correo.");
    }

    /**
     * Cambia la contraseña de quien tiene la sesión.
     * @param request contraseña actual y nueva.
     * @param token sesión.
     * @param http petición, para la IP.
     */
    @PutMapping("/password")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody Requests.ChangePassword request, @AuthenticationPrincipal Jwt token,
            HttpServletRequest http) {
        passwords.change(Long.parseLong(token.getSubject()), request.currentPassword(), request.newPassword(),
                clientAddress.of(http));
    }

    /**
     * Primer paso para entrar.
     * @param request correo, contraseña y aparato.
     * @param http petición, para la IP.
     * @return el reto del código, o la sesión.
     */
    @PostMapping("/login")
    Responses.Access login(@Valid @RequestBody Requests.Login request, HttpServletRequest http) {
        return logins.login(request, clientAddress.of(http));
    }

    /**
     * Segundo paso: confirma el código.
     * @param request reto, código y aparato.
     * @param http petición, para la IP y el tipo de equipo.
     * @return la sesión, o los teléfonos si hay que quitar uno.
     */
    @PostMapping("/login/verify")
    Responses.Access verify(@Valid @RequestBody Requests.Verify request, HttpServletRequest http) {
        return logins.verify(request, clientAddress.of(http), deviceName(http.getHeader("User-Agent")));
    }

    /**
     * @param token sesión.
     * @return los teléfonos de la cuenta.
     */
    @GetMapping("/devices")
    @PreAuthorize("hasRole('CLIENT')")
    List<Responses.Device> devices(@AuthenticationPrincipal Jwt token) {
        return devices.list(Long.parseLong(token.getSubject()), token.getClaimAsString("sessionId"));
    }

    /**
     * Quita un teléfono.
     * @param deviceId id del teléfono.
     * @param token sesión.
     */
    @DeleteMapping("/devices/{deviceId}")
    @PreAuthorize("hasRole('CLIENT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeDevice(@PathVariable long deviceId, @AuthenticationPrincipal Jwt token) {
        devices.remove(Long.parseLong(token.getSubject()), deviceId);
    }

    /**
     * Solo para que la persona distinga sus teléfonos; no decide nada.
     * @param agent cabecera User-Agent.
     * @return un nombre entendible del equipo.
     */
    private static String deviceName(String agent) {
        var text = agent == null ? "" : agent;
        for (var known : new String[] {"Android", "iPhone", "iPad", "Windows", "Mac", "Linux"}) {
            if (text.contains(known)) {
                return known.equals("Android") || known.startsWith("i") ? "Teléfono " + known : "Computadora " + known;
            }
        }
        return "Otro equipo";
    }

    /**
     * Vuelve a enviar el código.
     * @param request reto en curso.
     */
    @PostMapping("/login/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@Valid @RequestBody Requests.Resend request) {
        logins.resend(request.challengeId());
    }

    /**
     * Alarga la sesión.
     * @param token sesión actual.
     * @return la sesión nueva.
     */
    @PostMapping("/session/renew")
    @PreAuthorize("isAuthenticated()")
    Responses.Session renew(@AuthenticationPrincipal Jwt token) {
        return sessions.renew(token);
    }

    /**
     * Cierra la sesión.
     * @param token sesión.
     */
    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt token) {
        sessions.close(token);
    }
}
