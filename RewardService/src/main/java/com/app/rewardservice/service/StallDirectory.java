package com.app.rewardservice.service;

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
}
