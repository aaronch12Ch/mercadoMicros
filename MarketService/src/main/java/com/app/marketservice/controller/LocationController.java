package com.app.marketservice.controller;

import com.app.marketservice.dto.Requests;
import com.app.marketservice.exception.ApiException;
import com.app.marketservice.model.Market;
import com.app.marketservice.model.Zone;
import com.app.marketservice.repository.MarketRepository;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class LocationController {

    private final MarketRepository markets;

    LocationController(MarketRepository markets) {
        this.markets = markets;
    }

    @GetMapping("/zones")
    List<Zone> zones(@RequestParam(defaultValue = "0") int page) {
        return markets.zones(page);
    }

    @PostMapping("/zones")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createZone(@Valid @RequestBody Requests.Zone request) {
        return Map.of("id", markets.createZone(request));
    }

    @PutMapping("/zones/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateZone(@PathVariable long id, @Valid @RequestBody Requests.Zone request) {
        require(markets.updateZone(id, request));
    }

    @DeleteMapping("/zones/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteZone(@PathVariable long id) {
        require(markets.deleteZone(id));
    }

    @GetMapping("/markets")
    List<Market> markets(@RequestParam(required = false) Long zoneId,
            @RequestParam(defaultValue = "0") int page) {
        return markets.markets(zoneId, page);
    }

    @GetMapping("/markets/{id}")
    Market market(@PathVariable long id) {
        return markets.market(id).orElseThrow(LocationController::missing);
    }

    @PostMapping("/markets")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createMarket(@Valid @RequestBody Requests.Market request) {
        return Map.of("id", markets.createMarket(request));
    }

    @PutMapping("/markets/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateMarket(@PathVariable long id, @Valid @RequestBody Requests.Market request) {
        require(markets.updateMarket(id, request));
    }

    @DeleteMapping("/markets/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteMarket(@PathVariable long id) {
        require(markets.deleteMarket(id));
    }

    private static void require(boolean found) {
        if (!found) {
            throw missing();
        }
    }

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "No existe.");
    }
}
