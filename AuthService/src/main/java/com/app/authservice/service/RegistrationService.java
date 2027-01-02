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
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

    // Cada registro manda un correo, y la cuota de correo es la misma que usan los códigos para entrar.
    private static final int maxPerAddressPerHour = 10;
    private static final int maxPerDay = 100;
    private static final int maxPerMailboxPerDay = 3;
    /** Versión vigente del aviso de privacidad y los términos; la web publica el texto con esta misma fecha. */
    private static final String termsVersion = "2026-12-31";

    private final AccountRepository accounts;
    private final TemporaryStore store;
    private final PasswordEncoder encoder;
    private final Links links;
    private final SessionService sessions;
    private final Clock clock;
    private final TransactionTemplate transaction;

    RegistrationService(AccountRepository accounts, PasswordEncoder encoder, Links links, SessionService sessions,
            Clock clock, TemporaryStore store, TransactionTemplate transaction) {
        this.transaction = transaction;
        this.store = store;
        this.accounts = accounts;
        this.encoder = encoder;
        this.links = links;
        this.sessions = sessions;
        this.clock = clock;
    }

    /**
     * Responde igual exista o no la cuenta. La contraseña se cifra y el correo se manda sin tener abierta una conexión a la base: el servicio de correo puede tardar y las conexiones son pocas.
     * @param request datos del formulario.
     * @param address IP.
     */
    public void register(Requests.Register request, String address) {
        Passwords.check(request.password());
        if (!termsVersion.equals(request.acceptedTerms())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "El aviso de privacidad y los términos cambiaron. Recarga la página.");
        }
        var email = Passwords.normalizeEmail(request.email());
        var name = request.name().strip();
        // Se cuenta antes de buscar la cuenta, para que el límite no delate qué correos existen.
        limit("registrations:address:" + address, maxPerAddressPerHour, Duration.ofHours(1));
        limit("registrations:mailbox:" + mailbox(email), maxPerMailboxPerDay, Duration.ofDays(1));
        limit("registrations:all", maxPerDay, Duration.ofDays(1));
        var hash = encoder.encode(request.password());
        var pending = transaction.execute(status -> save(request, email, name, hash, address));
        if (pending == null) {
            return;
        }
        try {
            links.deliver(pending.token(), email, name, LinkPurpose.CONFIRMATION);
        } catch (RuntimeException failure) {
            // Sin correo no hay forma de confirmar: se deja todo como para volver a intentarlo.
            transaction.executeWithoutResult(status -> discard(pending));
            throw failure;
        }
        log.info("event=registration email={}", Passwords.mask(email));
    }

    /**
     * Crea la cuenta pendiente o rehace una vencida.
     * @param request datos.
     * @param email correo.
     * @param name nombre.
     * @param hash contraseña cifrada.
     * @param address IP.
     * @return el registro pendiente, o null si no hay nada que enviar.
     */
    private Pending save(Requests.Register request, String email, String name, String hash, String address) {
        var existing = accounts.findByEmail(email);
        long id;
        if (existing.isEmpty()) {
            id = accounts.create(name, email, request.phone(), hash, false, Role.CLIENT);
        } else {
            var account = existing.get();
            // Solo se rehace un registro propio que venció: ni cuentas activas ni invitaciones.
            if (account.enabled() || account.linkPurpose() != LinkPurpose.CONFIRMATION
                    || account.linkExpiresAt().isAfter(clock.instant())) {
                return null;
            }
            id = account.id();
            accounts.replacePending(id, name, request.phone(), hash);
        }
        accounts.recordConsent(id, email, request.acceptedTerms(), address, clock.instant());
        return new Pending(id, existing.isEmpty(), links.save(id, LinkPurpose.CONFIRMATION));
    }

    /**
     * Deshace un registro cuyo correo no salió.
     * @param pending registro.
     */
    private void discard(Pending pending) {
        if (pending.created()) {
            accounts.delete(pending.id());
        } else {
            accounts.expireLink(Passwords.fingerprint(pending.token()), clock.instant());
        }
    }

    /**
     * ana+1@x y ana+2@x llegan al mismo buzón.
     * @param email correo.
     * @return el buzón sin la parte «+algo».
     */
    private static String mailbox(String email) {
        return email.replaceFirst("\\+[^@]*@", "@");
    }

    /**
     * La confirmación no pide contraseña; la invitación y la recuperación sí.
     * @param token código del enlace.
     * @param password contraseña nueva, o null.
     */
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

    /**
     * Lanza error 429 si se pasa del máximo.
     * @param key contador.
     * @param max máximo.
     * @param window periodo.
     */
    private void limit(String key, int max, Duration window) {
        if (store.increment(key, window) > max) {
            store.decrement(key);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Se alcanzó el límite de registros. Intenta más tarde.", store.timeToLive(key));
        }
    }

    private record Pending(long id, boolean created, String token) {
    }

    /** @return el error de enlace vencido. */
    private static ApiException invalidLink() {
        return new ApiException(HttpStatus.GONE, "El enlace venció o ya se usó.");
    }
}
