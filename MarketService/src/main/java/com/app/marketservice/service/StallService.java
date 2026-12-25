package com.app.marketservice.service;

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

    private final MarketRepository markets;
    private final UserDirectory users;

    StallService(MarketRepository markets, UserDirectory users) {
        this.markets = markets;
        this.users = users;
    }

    public Stall find(long id) {
        return markets.stall(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "El local no existe."));
    }

    public Stall create(Requests.Stall request) {
        return find(markets.createStall(request));
    }

    public Stall update(long id, Requests.Stall request) {
        find(id);
        if (request.version() == null || !markets.updateStall(id, request)) {
            throw new ApiException(HttpStatus.CONFLICT, "El local cambió. Vuelve a cargarlo antes de guardar.");
        }
        return find(id);
    }

    public void delete(long id) {
        if (!markets.deleteStall(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "El local no existe.");
        }
        log.info("event=stall_deleted stallId={}", id);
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

    public void addMember(long id, long userId) {
        find(id);
        if (!users.isWorker(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Esa cuenta no es de un trabajador.");
        }
        if (markets.stallOf(userId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Ese trabajador ya atiende un local.");
        }
        markets.addMember(id, userId);
        log.info("event=member_added stallId={} userId={}", id, userId);
    }

    public void removeMember(long id, long userId) {
        if (!markets.removeMember(id, userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Ese trabajador no atiende este local.");
        }
        log.info("event=member_removed stallId={} userId={}", id, userId);
    }
}
