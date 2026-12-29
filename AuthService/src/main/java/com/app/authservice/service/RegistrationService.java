package com.app.authservice.service;

import com.app.authservice.dto.Requests;
import com.app.authservice.exception.ApiException;
import com.app.authservice.model.LinkPurpose;
import com.app.authservice.model.Role;
import com.app.authservice.repository.AccountRepository;
import com.app.authservice.repository.TemporaryStore;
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

    // Cada registro manda un correo, y la cuota de correo es la misma que usan los códigos para entrar.
    private static final int maxPerAddressPerHour = 10;
    private static final int maxPerDay = 100;

    private final AccountRepository accounts;
    private final TemporaryStore store;
    private final PasswordEncoder encoder;
    private final Links links;
    private final SessionService sessions;
    private final Clock clock;

    RegistrationService(AccountRepository accounts, PasswordEncoder encoder, Links links, SessionService sessions,
            Clock clock, TemporaryStore store) {
        this.store = store;
        this.accounts = accounts;
        this.encoder = encoder;
        this.links = links;
        this.sessions = sessions;
        this.clock = clock;
    }

    /** Responde igual exista o no la cuenta. Si el correo falla, la transacción se deshace. */
    @Transactional
    public void register(Requests.Register request, String address) {
        Passwords.check(request.password());
        // Se cuenta antes de buscar la cuenta, para que el límite no delate qué correos existen.
        limit("registrations:address:" + address, maxPerAddressPerHour, Duration.ofHours(1));
        limit("registrations:all", maxPerDay, Duration.ofDays(1));
        var email = Passwords.normalizeEmail(request.email());
        var name = request.name().strip();
        var hash = encoder.encode(request.password());
        var existing = accounts.findByEmail(email);
        long id;
        if (existing.isEmpty()) {
            id = accounts.create(name, email, request.phone(), hash, false, Role.CLIENT);
        } else {
            var account = existing.get();
            // Solo se rehace un registro propio que venció: ni cuentas activas ni invitaciones.
            if (account.enabled() || account.linkPurpose() != LinkPurpose.CONFIRMATION
                    || account.linkExpiresAt().isAfter(clock.instant())) {
                return;
            }
            id = account.id();
            accounts.replacePending(id, name, request.phone(), hash);
        }
        links.send(id, email, name, LinkPurpose.CONFIRMATION);
        log.info("event=registration email={}", Passwords.mask(email));
    }

    /** La confirmación no pide contraseña; la invitación y la recuperación sí. */
    @Transactional
    public void activate(String token, String password) {
        var hash = Passwords.fingerprint(token);
        var account = accounts.findByLink(hash, clock.instant()).orElseThrow(RegistrationService::invalidLink);
        String newPasswordHash = null;
        if (account.linkPurpose() != LinkPurpose.CONFIRMATION) {
            if (password == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Escribe una contraseña.");
            }
            Passwords.check(password);
            newPasswordHash = encoder.encode(password);
        }
        if (!accounts.useLink(hash, clock.instant(), newPasswordHash)) {
            throw invalidLink();
        }
        sessions.publishVersion(account.id(), account.accountVersion() + 1);
        log.info("event=link_used purpose={} userId={}", account.linkPurpose(), account.id());
    }

    private void limit(String key, int max, Duration window) {
        if (store.increment(key, window) > max) {
            store.decrement(key);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Se alcanzó el límite de registros. Intenta más tarde.", store.timeToLive(key));
        }
    }

    private static ApiException invalidLink() {
        return new ApiException(HttpStatus.GONE, "El enlace venció o ya se usó.");
    }
}
