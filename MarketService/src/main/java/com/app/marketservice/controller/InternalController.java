package com.app.marketservice.controller;

import com.app.marketservice.model.MarketSummary;
import com.app.marketservice.repository.MarketRepository;
import com.app.marketservice.repository.StallRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Para que otros servicios sepan qué local atiende un trabajador. */
@RestController
public class InternalController {

    private final MarketRepository markets;
    private final StallRepository stallData;

    InternalController(MarketRepository markets, StallRepository stallData) {
        this.stallData = stallData;
        this.markets = markets;
    }

    /**
     * @param marketId mercado.
     * @return los ids de sus locales.
     */
    @GetMapping("/internal/markets/{marketId}/stalls")
    @PreAuthorize("hasRole('SERVICE')")
    List<Long> stalls(@PathVariable long marketId) {
        return stallData.stallIds(marketId);
    }

    /**
     * @param marketId mercado.
     * @return tarifas, ubicación y locales abiertos; 404 si no existe.
     */
    @GetMapping("/internal/markets/{marketId}/ordering")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<Map<String, Object>> ordering(@PathVariable long marketId) {
        return markets.delivery(marketId)
                .map(delivery -> {
                    // HashMap porque un mercado puede no tener ubicación todavía.
                    var body = new HashMap<String, Object>();
                    body.put("deliveryFee", delivery.deliveryFee());
                    body.put("includedKm", delivery.includedKm());
                    body.put("feePerKm", delivery.feePerKm());
                    body.put("latitude", delivery.latitude());
                    body.put("longitude", delivery.longitude());
                    body.put("stalls", stallData.stallStates(marketId));
                    return ResponseEntity.<Map<String, Object>>ok(body);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * @param zoneId zona.
     * @return sus mercados; 404 si la zona no existe.
     */
    @GetMapping("/internal/zones/{zoneId}/markets")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<List<MarketSummary>> zoneMarkets(@PathVariable long zoneId) {
        return markets.zoneExists(zoneId)
                ? ResponseEntity.ok(markets.summaries(zoneId))
                : ResponseEntity.notFound().build();
    }

    /**
     * @param marketId mercado.
     * @return su nombre, dirección y locales.
     */
    @GetMapping("/internal/markets/{marketId}/summary")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<MarketSummary> summary(@PathVariable long marketId) {
        return ResponseEntity.of(markets.summary(marketId));
    }

    /**
     * @param userId trabajador.
     * @return su local; 404 si no tiene.
     */
    @GetMapping("/internal/members/{userId}")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<Map<String, Long>> stallOf(@PathVariable long userId) {
        return stallData.stallOf(userId)
                .map(stall -> ResponseEntity.ok(Map.of("stallId", stall)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
