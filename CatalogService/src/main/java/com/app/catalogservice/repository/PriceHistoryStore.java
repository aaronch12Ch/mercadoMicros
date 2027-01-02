package com.app.catalogservice.repository;

import com.app.catalogservice.model.PriceChange;
import java.util.List;

public interface PriceHistoryStore {

    /**
     * Guarda un cambio; repetirlo no duplica.
     * Guardar dos veces el mismo evento deja una sola entrada.
     * @param change cambio.
     */
    void save(PriceChange change);

    /**
     * @param stallId local.
     * @param productId producto, o null.
     * @param page número de página.
     * @return los cambios.
     */
    List<PriceChange> find(long stallId, Long productId, int page);
}
