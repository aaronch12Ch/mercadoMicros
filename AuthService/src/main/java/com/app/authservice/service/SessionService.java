package com.app.authservice.service;

import com.app.authservice.dto.Responses;
import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Account;
import com.app.authservice.model.Role;
import com.app.authservice.repository.AccountRepository;
import com.app.authservice.repository.TemporaryStore;
import com.app.authservice.security.TokenService;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class SessionService {

    private static final Duration shortLifetime = Duration.ofSeconds(630);
    private static final Duration courierLifetime = Duration.ofHours(8);
    private static final int shortRenewals = 2;
    private static final Duration keepFor = Duration.ofHours(9);

    private final AccountRepository accounts;
    private final TemporaryStore store;
    private final TokenService tokens;
    private final Clock clock;

    SessionService(AccountRepository accounts, TemporaryStore store, TokenService tokens, Clock clock) {
        this.accounts = accounts;
        this.store = store;
        this.tokens = tokens;
        this.clock = clock;
    }

    Responses.Session open(Account account) {
        return open(account, UUID.randomUUID().toString());
    }

    Responses.Session open(Account account, String sessionId) {
        int renewals = keepsLongToken(account) ? 0 : shortRenewals;
        return issue(account, sessionId, renewals);
    }

    public Responses.Session renew(Jwt current) {
        int renewals = ((Number) current.getClaim("renewalsLeft")).intValue();
        if (renewals <= 0) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ya no quedan renovaciones. Inicia sesión de nuevo.");
        }
        var account = accounts.findById(Long.parseLong(current.getSubject())).orElseThrow();
        // El token anterior vence solo; la sesión es la misma, así que cerrarla anula todos.
        return issue(account, current.getClaimAsString("sessionId"), renewals - 1);
    }

    public void close(Jwt current) {
        close(current.getClaimAsString("sessionId"));
    }

    void close(String sessionId) {
        store.put("session:closed:" + sessionId, "1", keepFor);
    }

    /** Deja sin efecto, en todos los servicios, los tokens emitidos antes de esta versión. */
    void publishVersion(long userId, int version) {
        var key = "account:version:" + userId;
        store.raise(key, version, keepFor);
        // Si el cambio no llega a guardarse en la base, se regresa a la versión que sí quedó.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        store.put(key, String.valueOf(version - 1), keepFor);
                    }
                }
            });
        }
    }

    public boolean isActive(Jwt token) {
        if (store.get("session:closed:" + token.getClaimAsString("sessionId")).isPresent()) {
            return false;
        }
        int version = ((Number) token.getClaim("accountVersion")).intValue();
        return accounts.findById(Long.parseLong(token.getSubject()))
                .filter(account -> account.enabled() && account.accountVersion() == version)
                .isPresent();
    }

    private Responses.Session issue(Account account, String sessionId, int renewals) {
        var lifetime = keepsLongToken(account) ? courierLifetime : shortLifetime;
        var expiresAt = clock.instant().plus(lifetime);
        var roles = account.roles().stream().map(Role::name).toList();
        // Los demás servicios leen esta versión para rechazar tokens anulados.
        store.raise("account:version:" + account.id(), account.accountVersion(), keepFor);
        var token = tokens.issue(account.id(), roles, sessionId, account.accountVersion(), renewals, expiresAt);
        return new Responses.Session(token, expiresAt, lifetime.toSeconds(), renewals, roles);
    }

    // Al repartidor no se le puede vencer el token a media entrega: la web le aplica los mismos avisos
    // que a los demás y los detiene mientras lleva un pedido.
    private static boolean keepsLongToken(Account account) {
        return account.roles().contains(Role.COURIER)
                && !account.roles().contains(Role.ADMIN) && !account.roles().contains(Role.WORKER);
    }
}
