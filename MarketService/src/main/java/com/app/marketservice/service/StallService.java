package com.app.marketservice.service;

import com.app.marketservice.event.AuditOutbox;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import com.app.marketservice.dto.Requests;
import com.app.marketservice.exception.ApiException;
import com.app.marketservice.model.Stall;
import com.app.marketservice.repository.MarketRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class StallService {

    private static final Logger log = LoggerFactory.getLogger(StallService.class);

    private final AuditOutbox audit;
    private final MarketRepository markets;
    private final UserDirectory users;

    StallService(MarketRepository markets, UserDirectory users,
            AuditOutbox audit) {
        this.audit = audit;
        this.markets = markets;
        this.users = users;
    }

    public Stall find(long id) {
        return markets.stall(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "El local no existe."));
    }

    @Transactional
    public Stall create(Requests.Stall request) {
        var stall = find(markets.createStall(request));
        audit.record("STALL", "CREATED", stall.id(), stall.id(), null, audit.snapshot("stalls", stall.id()));
        return stall;
    }

    @Transactional
    public Stall update(long id, Requests.Stall request) {
        find(id);
        var before = audit.snapshot("stalls", id);
        if (request.version() == null || !markets.updateStall(id, request)) {
            throw new ApiException(HttpStatus.CONFLICT, "El local cambió. Vuelve a cargarlo antes de guardar.");
        }
        audit.record("STALL", "UPDATED", id, id, before, audit.snapshot("stalls", id));
        return find(id);
    }

    @Transactional
    public void delete(long id) {
        var before = audit.snapshot("stalls", id);
        if (!markets.deleteStall(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "El local no existe.");
        }
        audit.record("STALL", "DELETED", id, id, before, null);
        log.info("event=stall_deleted stallId={}", id);
    }

    @Transactional
    public void authorize(long id) {
        find(id);
        markets.authorize(id);
        audit.record("STALL", "AUTHORIZED", id, id, null, null);
    }

    /** El rol no basta: un trabajador solo puede tocar el local que atiende. */
    public void setOpen(long id, boolean open, long actorId, boolean administrator) {
        if (!administrator && markets.stallOf(actorId).filter(stall -> stall == id).isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ese local no es tuyo.");
        }
        find(id);
        markets.setOpen(id, open);
    }

    public Stall mine(long userId) {
        return markets.stallOf(userId).map(this::find)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Todavía no tienes un local asignado."));
    }

    public List<Long> members(long id) {
        find(id);
        return markets.members(id);
    }

    @Transactional
    public void addMember(long id, long userId) {
        find(id);
        if (!users.isWorker(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Esa cuenta no es de un trabajador.");
        }
        if (markets.stallOf(userId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Ese trabajador ya atiende un local.");
        }
        markets.addMember(id, userId);
        audit.record("STALL", "MEMBER_ADDED", id, id, null, audit.toJson(Map.of("userId", userId)));
        log.info("event=member_added stallId={} userId={}", id, userId);
    }

    @Transactional
    public void removeMember(long id, long userId) {
        if (!markets.removeMember(id, userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Ese trabajador no atiende este local.");
        }
        audit.record("STALL", "MEMBER_REMOVED", id, id, audit.toJson(Map.of("userId", userId)), null);
        log.info("event=member_removed stallId={} userId={}", id, userId);
    }
}
