package com.app.marketservice.model;

import java.util.List;

/** Lo que el repartidor necesita para ubicar un mercado y sus locales. */
public record MarketSummary(long id, String name, String address, List<Spot> stalls) {

    public record Spot(long id, String name, String number) {
    }
}
