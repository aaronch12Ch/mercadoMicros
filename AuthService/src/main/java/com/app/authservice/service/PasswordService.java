package com.app.authservice.service;

import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Account;
import com.app.authservice.model.LinkPurpose;
import com.app.authservice.repository.AccountRepository;
import com.app.authservice.repository.TemporaryStore;
import java.time.Duration;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class PasswordService {

    private static final Logger log = LoggerFactory.getLogger(PasswordService.class);
    private static final int maxRecoveries = 3;

    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final TemporaryStore store;
    private final Attempts attempts;
    private final Links links;
    private final SessionService sessions;
    private final Executor background;

    PasswordService(AccountRepository accounts, PasswordEncoder encoder, TemporaryStore store, Attempts attempts,
            Links links, SessionService sessions, @Qualifier("background") Executor background) {
        this.accounts = accounts;
        this.encoder = encoder;
        this.store = store;
        this.attempts = attempts;
        this.links = links;
        this.sessions = sessions;
        this.background = background;
    }

    /**
     * Todo ocurre en segundo plano: responde igual de rápido exista o no la cuenta.
     * @param email cuenta a la que se le manda el enlace, si existe.
     */
    public void recover(String email) {
        var normalized = Passwords.normalizeEmail(email);
        background.execute(() -> {
            try {
                accounts.findByEmail(normalized).filter(Account::enabled).ifPresent(this::sendRecovery);
            } catch (RuntimeException failure) {
                log.error("event=recovery_failed error={}", failure.getClass().getName());
            }
        });
    }

    /**
     * Cambia la contraseña y cierra las sesiones.
     * @param userId usuario.
     * @param current contraseña actual.
     * @param next contraseña nueva.
     * @param address IP.
     */
    public void change(long userId, String current, String next, String address) {
        var account = accounts.findById(userId).orElseThrow();
        var attempt = attempts.start(account.email(), address);
        if (!encoder.matches(current, account.passwordHash())) {
            attempts.failed(attempt);
            throw new ApiException(HttpStatus.BAD_REQUEST, "La contraseña actual no es correcta.");
        }
        attempts.succeeded(attempt);
        Passwords.check(next);
        accounts.changePassword(userId, encoder.encode(next));
        sessions.publishVersion(userId, account.accountVersion() + 1);
        log.info("event=password_changed userId={}", userId);
    }

    /**
     * Envía el enlace de recuperación (máximo 3 por hora).
     * @param account cuenta.
     */
    private void sendRecovery(Account account) {
        if (store.increment("recoveries:" + account.id(), Duration.ofHours(1)) > maxRecoveries) {
            return;
        }
        links.send(account.id(), account.email(), account.name(), LinkPurpose.RECOVERY);
        log.info("event=recovery_sent userId={}", account.id());
    }
}
