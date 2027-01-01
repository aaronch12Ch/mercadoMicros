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

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Responses.Message register(@Valid @RequestBody Requests.Register request, HttpServletRequest http) {
        registration.register(request, clientAddress.of(http));
        return new Responses.Message("Revisa tu correo para confirmar la cuenta.");
    }

    @PostMapping("/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void activate(@Valid @RequestBody Requests.Activate request) {
        registration.activate(request.token(), request.password());
    }

    @PostMapping("/password/recover")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Responses.Message recover(@Valid @RequestBody Requests.Recover request) {
        passwords.recover(request.email());
        return new Responses.Message("Si la cuenta existe, te enviamos un correo.");
    }

    @PutMapping("/password")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody Requests.ChangePassword request, @AuthenticationPrincipal Jwt token,
            HttpServletRequest http) {
        passwords.change(Long.parseLong(token.getSubject()), request.currentPassword(), request.newPassword(),
                clientAddress.of(http));
    }

    @PostMapping("/login")
    Responses.Access login(@Valid @RequestBody Requests.Login request, HttpServletRequest http) {
        return logins.login(request, clientAddress.of(http));
    }

    @PostMapping("/login/verify")
    Responses.Access verify(@Valid @RequestBody Requests.Verify request, HttpServletRequest http) {
        return logins.verify(request, clientAddress.of(http), deviceName(http.getHeader("User-Agent")));
    }

    @GetMapping("/devices")
    @PreAuthorize("hasRole('CLIENT')")
    List<Responses.Device> devices(@AuthenticationPrincipal Jwt token) {
        return devices.list(Long.parseLong(token.getSubject()), token.getClaimAsString("sessionId"));
    }

    @DeleteMapping("/devices/{deviceId}")
    @PreAuthorize("hasRole('CLIENT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeDevice(@PathVariable long deviceId, @AuthenticationPrincipal Jwt token) {
        devices.remove(Long.parseLong(token.getSubject()), deviceId);
    }

    // Solo para que la persona distinga sus teléfonos; no decide nada.
    private static String deviceName(String agent) {
        var text = agent == null ? "" : agent;
        for (var known : new String[] {"Android", "iPhone", "iPad", "Windows", "Mac", "Linux"}) {
            if (text.contains(known)) {
                return known.equals("Android") || known.startsWith("i") ? "Teléfono " + known : "Computadora " + known;
            }
        }
        return "Otro equipo";
    }

    @PostMapping("/login/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@Valid @RequestBody Requests.Resend request) {
        logins.resend(request.challengeId());
    }

    @PostMapping("/session/renew")
    @PreAuthorize("isAuthenticated()")
    Responses.Session renew(@AuthenticationPrincipal Jwt token) {
        return sessions.renew(token);
    }

    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt token) {
        sessions.close(token);
    }
}
