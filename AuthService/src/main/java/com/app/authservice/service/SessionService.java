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
import java.util.Optional;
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

    /**
     * Cada cuenta tiene una sola sesión: desde otro aparato no se entra mientras siga abierta.
     * @param account cuenta.
     * @param device aparato que quiere entrar.
     */
    void requireFree(Account account, String device) {
        var active = activeOf(account);
        if (active.isPresent() && !active.get().device().equals(fingerprint(device))) {
            var remaining = store.timeToLive(activeKey(account.id()));
            throw new ApiException(HttpStatus.CONFLICT,
                    "Sesión activa en otro dispositivo. Ciérrala ahí o espera "
                            + Math.max(1, remaining.toMinutes()) + " minutos.", remaining);
        }
    }

    /**
     * Abre la sesión y la deja como la única de la cuenta.
     * @param account cuenta.
     * @param sessionId id de la sesión.
     * @param device aparato.
     * @return el token y su duración.
     */
    Responses.Session open(Account account, String sessionId, String device) {
        requireFree(account, device);
        // El mismo aparato vuelve a entrar, por ejemplo tras cerrar la app: lo anterior se cierra.
        activeOf(account).ifPresent(previous -> close(previous.sessionId()));
        int renewals = keepsLongToken(account) ? 0 : shortRenewals;
        var session = issue(account, sessionId, renewals);
        store.put(activeKey(account.id()),
                account.accountVersion() + ":" + sessionId + ":" + fingerprint(device), lifetimeOf(account));
        return session;
    }

    private record Active(String sessionId, String device) {
    }

    /**
     * Una sesión cerrada, o anterior a un cambio de contraseña, ya no ocupa la cuenta.
     * @param account cuenta.
     * @return la sesión abierta, si la hay.
     */
    private Optional<Active> activeOf(Account account) {
        return store.get(activeKey(account.id()))
                .map(value -> value.split(":", -1))
                .filter(value -> Integer.parseInt(value[0]) == account.accountVersion())
                .filter(value -> store.get("session:closed:" + value[1]).isEmpty())
                .map(value -> new Active(value[1], value[2]));
    }

    /**
     * @param userId usuario.
     * @return la clave donde se guarda su sesión abierta.
     */
    private static String activeKey(long userId) {
        return "session:active:" + userId;
    }

    /**
     * Sin identificador no se puede saber que es el mismo aparato.
     * @param device identificador del aparato, o null.
     * @return su huella.
     */
    private static String fingerprint(String device) {
        return Passwords.fingerprint(device == null ? UUID.randomUUID().toString() : device);
    }

    /**
     * @param account cuenta.
     * @return cuánto dura su token: 8 horas el repartidor, 630 segundos los demás.
     */
    private static Duration lifetimeOf(Account account) {
        return keepsLongToken(account) ? courierLifetime : shortLifetime;
    }

    /**
     * @param current token actual.
     * @return un token nuevo de la misma sesión; lanza error si no quedan renovaciones.
     */
    public Responses.Session renew(Jwt current) {
        int renewals = ((Number) current.getClaim("renewalsLeft")).intValue();
        if (renewals <= 0) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ya no quedan renovaciones. Inicia sesión de nuevo.");
        }
        var account = accounts.findById(Long.parseLong(current.getSubject())).orElseThrow();
        // El token anterior vence solo; la sesión es la misma, así que cerrarla anula todos.
        var sessionId = current.getClaimAsString("sessionId");
        if (activeOf(account).filter(active -> active.sessionId().equals(sessionId)).isPresent()) {
            store.expire(activeKey(account.id()), lifetimeOf(account));
        }
        return issue(account, sessionId, renewals - 1);
    }

    /** @param current token de la sesión que se cierra. */
    public void close(Jwt current) {
        close(current.getClaimAsString("sessionId"));
    }

    /** @param sessionId sesión que se cierra. */
    void close(String sessionId) {
        store.put("session:closed:" + sessionId, "1", keepFor);
    }

    /**
     * Deja sin efecto, en todos los servicios, los tokens emitidos antes de esta versión.
     * @param userId usuario.
     * @param version versión nueva de su cuenta.
     */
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

    /**
     * @param token token.
     * @return true si la sesión y la cuenta siguen válidas.
     */
    public boolean isActive(Jwt token) {
        if (store.get("session:closed:" + token.getClaimAsString("sessionId")).isPresent()) {
            return false;
        }
        int version = ((Number) token.getClaim("accountVersion")).intValue();
        return accounts.findById(Long.parseLong(token.getSubject()))
                .filter(account -> account.enabled() && account.accountVersion() == version)
                .isPresent();
    }

    /**
     * @param account cuenta.
     * @param sessionId sesión.
     * @param renewals renovaciones que quedan.
     * @return el token firmado con su duración.
     */
    private Responses.Session issue(Account account, String sessionId, int renewals) {
        var lifetime = lifetimeOf(account);
        var expiresAt = clock.instant().plus(lifetime);
        var roles = account.roles().stream().map(Role::name).toList();
        // Los demás servicios leen esta versión para rechazar tokens anulados.
        store.raise("account:version:" + account.id(), account.accountVersion(), keepFor);
        var token = tokens.issue(account.id(), roles, sessionId, account.accountVersion(), renewals, expiresAt);
        return new Responses.Session(token, expiresAt, lifetime.toSeconds(), renewals, roles);
    }

    /**
     * Al repartidor no se le puede vencer el token a media entrega: la web le aplica los mismos avisos que a los demás y los detiene mientras lleva un pedido.
     * @param account cuenta.
     * @return true si es repartidor y no además administrador o trabajador.
     */
    private static boolean keepsLongToken(Account account) {
        return account.roles().contains(Role.COURIER)
                && !account.roles().contains(Role.ADMIN) && !account.roles().contains(Role.WORKER);
    }
}
