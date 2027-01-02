package com.app.authservice.service;

import com.app.authservice.dto.Requests;
import com.app.authservice.dto.Responses;
import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Account;
import com.app.authservice.repository.AccountRepository;
import com.app.authservice.repository.TemporaryStore;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class LoginService {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);
    private static final Duration window = Duration.ofMinutes(15);
    private static final Duration codeLifetime = Duration.ofMinutes(10);
    private static final int maxCodeErrors = 5;
    private static final int maxCodes = 5;

    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final TemporaryStore store;
    private final Notifier notifier;
    private final SessionService sessions;
    private final DeviceService devices;
    private final String decoyHash;
    private final Attempts attempts;

    LoginService(AccountRepository accounts, PasswordEncoder encoder, TemporaryStore store, Notifier notifier,
            SessionService sessions, Attempts attempts, DeviceService devices) {
        this.devices = devices;
        this.attempts = attempts;
        this.accounts = accounts;
        this.encoder = encoder;
        this.store = store;
        this.notifier = notifier;
        this.sessions = sessions;
        this.decoyHash = encoder.encode(Passwords.randomToken());
    }

    /**
     * Comprueba correo y contraseña.
     * @param request datos del acceso.
     * @param address IP.
     * @return el reto del código, o la sesión si el teléfono es conocido.
     */
    public Responses.Access login(Requests.Login request, String address) {
        var email = Passwords.normalizeEmail(request.email());
        var attempt = attempts.start(email, address);

        var account = accounts.findByEmail(email).filter(Account::enabled).orElse(null);
        // Se comprueba siempre un hash para tardar lo mismo si la cuenta no existe.
        var hash = account == null ? decoyHash : account.passwordHash();
        if (!encoder.matches(request.password(), hash) || account == null) {
            attempts.failed(attempt);
            log.warn("event=login_failed email={} address={}", Passwords.mask(email), address);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos.");
        }
        attempts.succeeded(attempt);

        // Antes de enviar el código, para no hacer esperar a quien no va a poder entrar.
        sessions.requireFree(account, request.deviceId());

        var known = devices.openOnKnown(account, request.deviceToken(), request.deviceId());
        if (known.isPresent()) {
            log.info("event=login_succeeded userId={} address={} knownDevice=true", account.id(), address);
            return Responses.Access.open(known.get(), null);
        }

        var challengeId = Passwords.randomToken();
        sendCode(account, challengeId);
        return Responses.Access.challenge(challengeId);
    }

    /** @param challengeId reto al que se le manda otro código. */
    public void resend(String challengeId) {
        sendCode(accountOf(challengeId), challengeId);
    }

    /**
     * Comprueba el código y abre la sesión.
     * @param request reto, código y aparato.
     * @param address IP.
     * @param deviceName nombre del equipo.
     * @return la sesión, o los teléfonos si hay que quitar uno.
     */
    public Responses.Access verify(Requests.Verify request, String address, String deviceName) {
        var challengeId = request.challengeId();
        var account = accountOf(challengeId);
        var codeKey = "code:" + challengeId;
        var expected = store.get(codeKey).orElseThrow(LoginService::expired);
        if (store.increment("code:errors:" + challengeId, codeLifetime) > maxCodeErrors) {
            store.delete(codeKey);
            throw expired();
        }
        if (!expected.equals(Passwords.fingerprint(request.code()))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "El código no es correcto.");
        }
        sessions.requireFree(account, request.deviceId());
        // El código no se gasta: con el mismo se confirma cuál teléfono quitar.
        var full = devices.blocking(account, request.deviceToken(), request.replaceDeviceId());
        if (!full.isEmpty()) {
            return Responses.Access.full(full);
        }
        // Solo quien logra borrarlo lo usa.
        if (!store.delete(codeKey)) {
            throw expired();
        }
        store.delete("challenge:" + challengeId);
        attempts.reset(account.email(), address);
        log.info("event=login_succeeded userId={} address={}", account.id(), address);
        var sessionId = UUID.randomUUID().toString();
        var deviceToken = DeviceService.limited(account)
                ? devices.register(account, request.deviceToken(), request.replaceDeviceId(), deviceName, sessionId)
                : null;
        return Responses.Access.open(sessions.open(account, sessionId, request.deviceId()), deviceToken);
    }

    /**
     * Genera un código, lo envía y anula el anterior.
     * @param account cuenta.
     * @param challengeId reto.
     */
    private void sendCode(Account account, String challengeId) {
        var countKey = "codes:" + account.id();
        if (store.increment(countKey, window) > maxCodes) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Demasiados códigos. Espera unos minutos.",
                    store.timeToLive(countKey));
        }
        var code = Passwords.randomCode();
        notifier.send(Notifier.Kind.ACCESS_CODE, account.email(), account.name(), code);
        // Un acceso nuevo anula el anterior.
        var currentKey = "login:" + account.id();
        store.get(currentKey).filter(previous -> !previous.equals(challengeId)).ifPresent(previous -> {
            store.delete("challenge:" + previous);
            store.delete("code:" + previous);
        });
        store.put(currentKey, challengeId, codeLifetime);
        // Lleva la versión: un código pedido antes de cambiar la contraseña ya no sirve.
        store.put("challenge:" + challengeId, account.id() + ":" + account.accountVersion(), codeLifetime);
        store.put("code:" + challengeId, Passwords.fingerprint(code), codeLifetime);
        store.delete("code:errors:" + challengeId);
    }

    /**
     * @param challengeId reto.
     * @return la cuenta que lo pidió; lanza error si venció.
     */
    private Account accountOf(String challengeId) {
        return store.get("challenge:" + challengeId)
                .map(value -> value.split(":"))
                .flatMap(value -> accounts.findById(Long.parseLong(value[0]))
                        .filter(account -> account.enabled()
                                && account.accountVersion() == Integer.parseInt(value[1])))
                .orElseThrow(LoginService::expired);
    }

    /** @return el error de código vencido. */
    private static ApiException expired() {
        return new ApiException(HttpStatus.GONE, "El código venció. Vuelve a iniciar sesión.");
    }
}
