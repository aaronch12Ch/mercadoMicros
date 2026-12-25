package com.app.catalogservice.repository;

import com.app.catalogservice.model.PriceChange;
import java.util.List;

public interface PriceHistoryStore {

    /** Guardar dos veces el mismo evento deja una sola entrada. */
    void save(PriceChange change);

    List<PriceChange> find(long stallId, Long productId, int page);
}
