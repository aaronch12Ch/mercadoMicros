package com.app.catalogservice.service;

import com.app.catalogservice.event.AuditOutbox;
import com.app.catalogservice.dto.Requests;
import com.app.catalogservice.exception.ApiException;
import com.app.catalogservice.model.Offer;
import com.app.catalogservice.model.PriceChange;
import com.app.catalogservice.repository.CatalogRepository;
import com.app.catalogservice.repository.OutboxRepository;
import com.app.catalogservice.repository.PriceHistoryStore;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OfferService {

    private final AuditOutbox audit;
    private final CatalogRepository catalog;
    private final OutboxRepository outbox;
    private final PriceHistoryStore history;
    private final StallDirectory stalls;

    OfferService(CatalogRepository catalog, OutboxRepository outbox, PriceHistoryStore history,
            StallDirectory stalls,
            AuditOutbox audit) {
        this.audit = audit;
        this.catalog = catalog;
        this.outbox = outbox;
        this.history = history;
        this.stalls = stalls;
    }

    /** Quién hace el cambio. */
    public record Actor(long userId, boolean administrator) {
    }

    public List<Offer> ofStall(long stallId, int page) {
        return catalog.offersOfStalls(List.of(stallId), page);
    }

    public List<Offer> ofMarket(long marketId, int page) {
        return catalog.offersOfStalls(stalls.stallsOfMarket(marketId), page);
    }

    public List<PriceChange> history(Actor actor, long stallId, Long productId, int page) {
        authorize(actor, stallId);
        return history.find(stallId, productId, page);
    }

    @Transactional
    public Offer create(Actor actor, long stallId, Requests.Offer request) {
        authorize(actor, stallId);
        if (actor.administrator() && !stalls.exists(stallId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "El local no existe.");
        }
        var offer = find(stallId, catalog.createOffer(stallId, request));
        outbox.priceChanged(offer, null, actor.userId());
        audit.record("PRICE", "CREATED", offer.id(), stallId, null, audit.snapshot("stall_products", offer.id()));
        return offer;
    }

    @Transactional
    public Offer update(Actor actor, long stallId, long id, Requests.OfferChange request) {
        authorize(actor, stallId);
        var before = find(stallId, id);
        // Guardar sin cambios no modifica nada.
        if (before.version() == request.version() && before.price().compareTo(request.price()) == 0
                && before.available() == request.available()) {
            return before;
        }
        var previous = audit.snapshot("stall_products", id);
        if (!catalog.updateOffer(id, request)) {
            throw new ApiException(HttpStatus.CONFLICT, "El precio cambió. Vuelve a cargarlo antes de guardar.");
        }
        var after = find(stallId, id);
        audit.record("PRICE", "UPDATED", id, stallId, previous, audit.snapshot("stall_products", id));
        if (before.price().compareTo(after.price()) != 0) {
            outbox.priceChanged(after, before.price(), actor.userId());
        }
        return after;
    }

    public void delete(Actor actor, long stallId, long id) {
        authorize(actor, stallId);
        find(stallId, id);
        catalog.deleteOffer(id);
    }

    // El rol no basta: un trabajador solo puede tocar el local que atiende.
    private void authorize(Actor actor, long stallId) {
        if (!actor.administrator()
                && stalls.stallOf(actor.userId()).filter(own -> own == stallId).isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ese local no es tuyo.");
        }
    }

    // El id debe pertenecer al local de la dirección: así no se alcanza lo de otro cambiando números.
    private Offer find(long stallId, long id) {
        return catalog.offer(id).filter(offer -> offer.stallId() == stallId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "No existe."));
    }
}
