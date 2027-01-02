package com.app.authservice.service;

import com.app.authservice.event.AuditOutbox;
import java.util.Map;
import com.app.authservice.config.AppProperties;
import com.app.authservice.dto.Requests;
import com.app.authservice.dto.Responses;
import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Account;
import com.app.authservice.model.LinkPurpose;
import com.app.authservice.model.Role;
import com.app.authservice.repository.AccountRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private static final int pageSize = 30;

    private final AuditOutbox audit;
    private final AccountRepository accounts;
    private final Links links;
    private final Attempts attempts;
    private final SessionService sessions;
    private final String mainEmail;

    UserService(AccountRepository accounts, Links links, Attempts attempts, SessionService sessions,
            AppProperties properties,
            AuditOutbox audit) {
        this.audit = audit;
        this.accounts = accounts;
        this.links = links;
        this.attempts = attempts;
        this.sessions = sessions;
        this.mainEmail = Passwords.normalizeEmail(properties.adminEmail());
    }

    /**
     * @param page número de página.
     * @return los usuarios.
     */
    public List<Responses.User> list(int page) {
        return accounts.page(Math.max(0, page), pageSize).stream().map(this::view).toList();
    }

    /**
     * Si el correo no sale, la transacción se deshace y la cuenta no se crea.
     * @param request nombre, correo y rol.
     * @return el usuario creado.
     */
    @Transactional
    public Responses.User invite(Requests.Invite request) {
        if (request.role() == Role.CLIENT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Los clientes se registran solos.");
        }
        var email = Passwords.normalizeEmail(request.email());
        var name = request.name().strip();
        long id;
        try {
            id = accounts.create(name, email, null, null, false, request.role());
        } catch (DuplicateKeyException duplicate) {
            throw new ApiException(HttpStatus.CONFLICT, "Ya existe una cuenta con ese correo.");
        }
        audit.record("USER", "INVITED", id, null, null, audit.toJson(Map.of("role", request.role())));
        links.send(id, email, name, LinkPurpose.INVITATION);
        log.info("event=user_invited userId={} role={}", id, request.role());
        return view(find(id));
    }

    /** @param id usuario con invitación pendiente. */
    @Transactional
    public void resendInvitation(long id) {
        var account = find(id);
        if (account.enabled() || account.linkPurpose() != LinkPurpose.INVITATION) {
            throw new ApiException(HttpStatus.CONFLICT, "Esa cuenta no tiene una invitación pendiente.");
        }
        links.send(id, account.email(), account.name(), LinkPurpose.INVITATION);
        log.info("event=invitation_resent userId={}", id);
    }

    /**
     * @param actorId quién lo hace.
     * @param id usuario.
     * @param role rol nuevo.
     */
    @Transactional
    public void changeRole(long actorId, long id, Role role) {
        var account = modifiable(actorId, id);
        accounts.changeRole(id, role);
        audit.record("USER", "ROLE_CHANGED", id, null, audit.toJson(Map.of("roles", account.roles())),
                audit.toJson(Map.of("role", role)));
        sessions.publishVersion(id, account.accountVersion() + 1);
        log.info("event=role_changed userId={} role={} by={}", id, role, actorId);
    }

    /** @param id usuario que se desbloquea. */
    public void unlock(long id) {
        attempts.unlock(find(id).email());
        log.info("event=user_unlocked userId={}", id);
    }

    /**
     * @param actorId quién lo hace.
     * @param id usuario.
     */
    @Transactional
    public void delete(long actorId, long id) {
        var account = modifiable(actorId, id);
        accounts.delete(id);
        audit.record("USER", "DELETED", id, null, audit.toJson(Map.of("roles", account.roles())), null);
        sessions.publishVersion(id, account.accountVersion() + 1);
        log.info("event=user_deleted userId={} by={}", id, actorId);
    }

    /**
     * Así siempre queda un administrador.
     * @param actorId quién lo hace.
     * @param id usuario.
     * @return la cuenta, si se puede modificar (ni la propia ni la principal).
     */
    private Account modifiable(long actorId, long id) {
        var account = find(id);
        if (id == actorId) {
            throw new ApiException(HttpStatus.FORBIDDEN, "No puedes modificar tu propia cuenta.");
        }
        if (account.email().equals(mainEmail)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "La cuenta principal no se puede modificar.");
        }
        return account;
    }

    /**
     * @param id usuario.
     * @return la cuenta; error 404 si no existe.
     */
    private Account find(long id) {
        return accounts.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "La cuenta no existe."));
    }

    /**
     * @param account cuenta.
     * @return sus datos para mostrar, sin contraseña.
     */
    private Responses.User view(Account account) {
        return new Responses.User(account.id(), account.name(), account.email(), account.phone(),
                account.roles().stream().map(Role::name).toList(), account.enabled(),
                account.linkPurpose() == LinkPurpose.INVITATION, account.email().equals(mainEmail));
    }
}
