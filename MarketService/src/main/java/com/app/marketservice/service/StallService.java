package com.app.marketservice.service;

import com.app.marketservice.event.AuditOutbox;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import com.app.marketservice.dto.Requests;
import com.app.marketservice.exception.ApiException;
import com.app.marketservice.model.Stall;
import com.app.marketservice.repository.StallRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class StallService {

    private static final Logger log = LoggerFactory.getLogger(StallService.class);

    private final AuditOutbox audit;
    private final StallRepository stallData;
    private final UserDirectory users;

    StallService(UserDirectory users,
            AuditOutbox audit, StallRepository stallData) {
        this.stallData = stallData;
        this.audit = audit;
        this.users = users;
    }

    /**
     * @param id local.
     * @return el local; 404 si no existe.
     */
    public Stall find(long id) {
        return stallData.stall(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "El local no existe."));
    }

    /**
     * @param request datos.
     * @return el local creado.
     */
    @Transactional
    public Stall create(Requests.Stall request) {
        var stall = find(stallData.createStall(request));
        audit.record("STALL", "CREATED", stall.id(), stall.id(), null, audit.snapshot("stalls", stall.id()));
        return stall;
    }

    /**
     * @param id local.
     * @param request datos y versión.
     * @return el local; error 409 si cambió entretanto.
     */
    @Transactional
    public Stall update(long id, Requests.Stall request) {
        find(id);
        var before = audit.snapshot("stalls", id);
        if (request.version() == null || !stallData.updateStall(id, request)) {
            throw new ApiException(HttpStatus.CONFLICT, "El local cambió. Vuelve a cargarlo antes de guardar.");
        }
        audit.record("STALL", "UPDATED", id, id, before, audit.snapshot("stalls", id));
        return find(id);
    }

    /** @param id local que se borra. */
    @Transactional
    public void delete(long id) {
        var before = audit.snapshot("stalls", id);
        if (!stallData.deleteStall(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "El local no existe.");
        }
        audit.record("STALL", "DELETED", id, id, before, null);
        log.info("event=stall_deleted stallId={}", id);
    }

    /** @param id local que se autoriza. */
    @Transactional
    public void authorize(long id) {
        find(id);
        stallData.authorize(id);
        audit.record("STALL", "AUTHORIZED", id, id, null, null);
    }

    /**
     * El rol no basta: un trabajador solo puede tocar el local que atiende.
     * @param id local.
     * @param open abierto o cerrado.
     * @param actorId quién lo hace.
     * @param administrator si es administrador.
     */
    public void setOpen(long id, boolean open, long actorId, boolean administrator) {
        if (!administrator && stallData.stallOf(actorId).filter(stall -> stall == id).isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ese local no es tuyo.");
        }
        find(id);
        stallData.setOpen(id, open);
    }

    /**
     * @param userId trabajador.
     * @return su local; 404 si no tiene.
     */
    public Stall mine(long userId) {
        return stallData.stallOf(userId).map(this::find)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Todavía no tienes un local asignado."));
    }

    /**
     * @param id local.
     * @return sus trabajadores.
     */
    public List<Long> members(long id) {
        find(id);
        return stallData.members(id);
    }

    /**
     * @param id local.
     * @param userId trabajador sin local.
     */
    @Transactional
    public void addMember(long id, long userId) {
        find(id);
        if (!users.isWorker(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Esa cuenta no es de un trabajador.");
        }
        if (stallData.stallOf(userId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Ese trabajador ya atiende un local.");
        }
        stallData.addMember(id, userId);
        audit.record("STALL", "MEMBER_ADDED", id, id, null, audit.toJson(Map.of("userId", userId)));
        log.info("event=member_added stallId={} userId={}", id, userId);
    }

    /**
     * @param id local.
     * @param userId trabajador.
     */
    @Transactional
    public void removeMember(long id, long userId) {
        if (!stallData.removeMember(id, userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Ese trabajador no atiende este local.");
        }
        audit.record("STALL", "MEMBER_REMOVED", id, id, audit.toJson(Map.of("userId", userId)), null);
        log.info("event=member_removed stallId={} userId={}", id, userId);
    }
}
