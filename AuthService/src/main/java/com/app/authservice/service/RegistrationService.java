package com.app.authservice.service;

import com.app.authservice.config.AppProperties;
import com.app.authservice.dto.Requests;
import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Role;
import com.app.authservice.repository.AccountRepository;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);
    private static final Duration linkLifetime = Duration.ofHours(48);

    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final Notifier notifier;
    private final AppProperties properties;
    private final Clock clock;

    RegistrationService(AccountRepository accounts, PasswordEncoder encoder, Notifier notifier,
            AppProperties properties, Clock clock) {
        this.accounts = accounts;
        this.encoder = encoder;
        this.notifier = notifier;
        this.properties = properties;
        this.clock = clock;
    }

    /** Responde igual exista o no la cuenta. Si el correo falla, la transacción se deshace. */
    @Transactional
    public void register(Requests.Register request) {
        Passwords.check(request.password());
        var email = Passwords.normalizeEmail(request.email());
        var name = request.name().strip();
        var hash = encoder.encode(request.password());
        var existing = accounts.findByEmail(email);
        long id;
        if (existing.isEmpty()) {
            id = accounts.create(name, email, request.phone(), hash, false, Role.CLIENT);
        } else {
            var account = existing.get();
            // Con un enlace vigente no se toca nada: otra persona no puede cambiar la contraseña pendiente.
            if (account.enabled() || account.linkExpiresAt() == null
                    || account.linkExpiresAt().isAfter(clock.instant())) {
                return;
            }
            id = account.id();
            accounts.replacePending(id, name, request.phone(), hash);
        }
        var token = Passwords.randomToken();
        accounts.saveLink(id, Passwords.fingerprint(token), clock.instant().plus(linkLifetime));
        notifier.send(Notifier.Kind.CONFIRMATION, email, name, properties.webUrl() + "/activar#" + token);
        log.info("event=registration email={}", Passwords.mask(email));
    }

    public void activate(String token) {
        if (!accounts.activate(Passwords.fingerprint(token), clock.instant())) {
            throw new ApiException(HttpStatus.GONE, "El enlace venció o ya se usó.");
        }
        log.info("event=account_activated");
    }
}
