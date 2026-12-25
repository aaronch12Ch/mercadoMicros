package com.app.rewardservice.service;

import java.util.Optional;

/** Lo que se le pregunta a MarketService. */
public interface StallDirectory {

    Optional<Long> stallOf(long userId);

    boolean exists(long stallId);
}
