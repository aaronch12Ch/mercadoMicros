package com.app.deliveryservice.service;

import java.util.List;
import java.util.Optional;

public interface Markets {

    record Market(long id, String name, String address, List<Spot> stalls) {
    }

    record Spot(long id, String name, String number) {
    }

    /** Vacío si la zona no existe. */
    Optional<List<Market>> inZone(long zoneId);

    Optional<Market> find(long marketId);
}
