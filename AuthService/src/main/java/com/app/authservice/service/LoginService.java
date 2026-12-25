package com.app.authservice.service;

import com.app.authservice.dto.Requests;
import com.app.authservice.dto.Responses;
import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Account;
import com.app.authservice.repository.AccountRepository;
import com.app.authservice.repository.TemporaryStore;
import java.time.Duration;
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
    private static final int maxPerEmail = 3;
    private static final int maxPerAddress = 10;
    private static final int maxCodeErrors = 5;
    private static final int maxCodes = 5;

    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final TemporaryStore store;
    private final Notifier notifier;
    private final SessionService sessions;
    private final String decoyHash;

    LoginService(AccountRepository accounts, PasswordEncoder encoder, TemporaryStore store, Notifier notifier,
            SessionService sessions) {
        this.accounts = accounts;
        this.encoder = encoder;
        this.store = store;
        this.notifier = notifier;
        this.sessions = sessions;
        this.decoyHash = encoder.encode(Passwords.randomToken());
    }

    public Responses.Challenge login(Requests.Login request, String address) {
        var email = Passwords.normalizeEmail(request.email());
        var emailKey = emailKey(email, address);
        var addressKey = "fail:address:" + address;
        // Se cuenta antes de comprobar para que las peticiones en paralelo no se salten el límite.
        long byEmail = attempt(emailKey, maxPerEmail);
        long byAddress = attempt(addressKey, maxPerAddress);

        var account = accounts.findByEmail(email).filter(Account::enabled).orElse(null);
        // Se comprueba siempre un hash para tardar lo mismo si la cuenta no existe.
        var hash = account == null ? decoyHash : account.passwordHash();
        if (!encoder.matches(request.password(), hash) || account == null) {
            if (byEmail >= maxPerEmail) {
                store.expire(emailKey, window);
            }
            if (byAddress >= maxPerAddress) {
                store.expire(addressKey, window);
            }
            log.warn("event=login_failed email={} address={}", Passwords.mask(email), address);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos.");
        }
        store.decrement(emailKey);
        store.decrement(addressKey);

        var challengeId = Passwords.randomToken();
        sendCode(account, challengeId);
        return new Responses.Challenge(challengeId);
    }

    public void resend(String challengeId) {
        sendCode(accountOf(challengeId), challengeId);
    }

    public Responses.Session verify(Requests.Verify request, String address) {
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
        // Solo quien logra borrarlo lo usa.
        if (!store.delete(codeKey)) {
            throw expired();
        }
        store.delete("challenge:" + challengeId);
        store.delete(emailKey(account.email(), address));
        log.info("event=login_succeeded userId={} address={}", account.id(), address);
        return sessions.open(account);
    }

    private void sendCode(Account account, String challengeId) {
        var countKey = "codes:" + account.id();
        if (store.increment(countKey, window) > maxCodes) {
            throw tooMany(store.timeToLive(countKey));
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
        store.put("challenge:" + challengeId, String.valueOf(account.id()), codeLifetime);
        store.put("code:" + challengeId, Passwords.fingerprint(code), codeLifetime);
        store.delete("code:errors:" + challengeId);
    }

    private Account accountOf(String challengeId) {
        return store.get("challenge:" + challengeId)
                .flatMap(id -> accounts.findById(Long.parseLong(id)))
                .filter(Account::enabled)
                .orElseThrow(LoginService::expired);
    }

    private long attempt(String key, int limit) {
        long count = store.increment(key, window);
        if (count > limit) {
            store.decrement(key);
            throw tooMany(store.timeToLive(key));
        }
        return count;
    }

    private static String emailKey(String email, String address) {
        return "fail:email:" + email + "|" + address;
    }

    private static ApiException tooMany(Duration wait) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Demasiados intentos. Espera unos minutos.", wait);
    }

    private static ApiException expired() {
        return new ApiException(HttpStatus.GONE, "El código venció. Vuelve a iniciar sesión.");
    }
}
