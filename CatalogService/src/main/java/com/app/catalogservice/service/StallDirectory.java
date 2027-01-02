package com.app.catalogservice.service;

import java.util.List;
import java.util.Optional;

/** Lo que se le pregunta a MarketService. */
public interface StallDirectory {

    /**
     * @param userId trabajador.
     * @return su local, si tiene.
     */
    Optional<Long> stallOf(long userId);

    /**
     * @param stallId local.
     * @return true si existe.
     */
    boolean exists(long stallId);

    /**
     * @param marketId mercado.
     * @return los ids de sus locales.
     */
    List<Long> stallsOfMarket(long marketId);
}
