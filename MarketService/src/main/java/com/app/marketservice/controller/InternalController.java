package com.app.marketservice.controller;

import com.app.marketservice.model.MarketSummary;
import com.app.marketservice.repository.MarketRepository;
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

    InternalController(MarketRepository markets) {
        this.markets = markets;
    }

    @GetMapping("/internal/markets/{marketId}/stalls")
    @PreAuthorize("hasRole('SERVICE')")
    List<Long> stalls(@PathVariable long marketId) {
        return markets.stallIds(marketId);
    }

    @GetMapping("/internal/markets/{marketId}/ordering")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<Map<String, Object>> ordering(@PathVariable long marketId) {
        return markets.deliveryFee(marketId)
                .map(fee -> ResponseEntity.ok(Map.<String, Object>of(
                        "deliveryFee", fee, "stalls", markets.stallStates(marketId))))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/internal/zones/{zoneId}/markets")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<List<MarketSummary>> zoneMarkets(@PathVariable long zoneId) {
        return markets.zoneExists(zoneId)
                ? ResponseEntity.ok(markets.summaries(zoneId))
                : ResponseEntity.notFound().build();
    }

    @GetMapping("/internal/markets/{marketId}/summary")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<MarketSummary> summary(@PathVariable long marketId) {
        return ResponseEntity.of(markets.summary(marketId));
    }

    @GetMapping("/internal/members/{userId}")
    @PreAuthorize("hasRole('SERVICE')")
    ResponseEntity<Map<String, Long>> stallOf(@PathVariable long userId) {
        return markets.stallOf(userId)
                .map(stall -> ResponseEntity.ok(Map.of("stallId", stall)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
