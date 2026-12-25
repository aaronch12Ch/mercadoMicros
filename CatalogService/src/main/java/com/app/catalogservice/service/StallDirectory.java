package com.app.catalogservice.service;

import java.util.List;
import java.util.Optional;

/** Lo que se le pregunta a MarketService. */
public interface StallDirectory {

    Optional<Long> stallOf(long userId);

    boolean exists(long stallId);

    List<Long> stallsOfMarket(long marketId);
}
