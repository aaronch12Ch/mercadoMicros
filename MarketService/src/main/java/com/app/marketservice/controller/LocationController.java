package com.app.marketservice.controller;

import com.app.marketservice.event.AuditOutbox;
import org.springframework.transaction.annotation.Transactional;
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

    private final AuditOutbox audit;
    private final MarketRepository markets;

    LocationController(MarketRepository markets,
            AuditOutbox audit) {
        this.audit = audit;
        this.markets = markets;
    }

    /**
     * @param page número de página.
     * @return las zonas.
     */
    @GetMapping("/zones")
    List<Zone> zones(@RequestParam(defaultValue = "0") int page) {
        return markets.zones(page);
    }

    /**
     * @param request datos de la zona.
     * @return el id nuevo.
     */
    @Transactional
    @PostMapping("/zones")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createZone(@Valid @RequestBody Requests.Zone request) {
        long id = markets.createZone(request);
        audit.record("ZONE", "CREATED", id, null, null, audit.snapshot("zones", id));
        return Map.of("id", id);
    }

    /**
     * @param id zona.
     * @param request datos nuevos.
     */
    @Transactional
    @PutMapping("/zones/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateZone(@PathVariable long id, @Valid @RequestBody Requests.Zone request) {
        var before = audit.snapshot("zones", id);
        require(markets.updateZone(id, request));
        audit.record("ZONE", "UPDATED", id, null, before, audit.snapshot("zones", id));
    }

    /** @param id zona que se borra. */
    @Transactional
    @DeleteMapping("/zones/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteZone(@PathVariable long id) {
        var before = audit.snapshot("zones", id);
        require(markets.deleteZone(id));
        audit.record("ZONE", "DELETED", id, null, before, null);
    }

    /**
     * @param zoneId zona, o null para todas.
     * @param page número de página.
     * @return los mercados.
     */
    @GetMapping("/markets")
    List<Market> markets(@RequestParam(required = false) Long zoneId,
            @RequestParam(defaultValue = "0") int page) {
        return markets.markets(zoneId, page);
    }

    /**
     * @param id mercado.
     * @return el mercado; 404 si no existe.
     */
    @GetMapping("/markets/{id}")
    Market market(@PathVariable long id) {
        return markets.market(id).orElseThrow(LocationController::missing);
    }

    /**
     * @param request datos del mercado.
     * @return el id nuevo.
     */
    @Transactional
    @PostMapping("/markets")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createMarket(@Valid @RequestBody Requests.Market request) {
        long id = markets.createMarket(request);
        audit.record("MARKET", "CREATED", id, null, null, audit.snapshot("markets", id));
        return Map.of("id", id);
    }

    /**
     * @param id mercado.
     * @param request datos nuevos.
     */
    @Transactional
    @PutMapping("/markets/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateMarket(@PathVariable long id, @Valid @RequestBody Requests.Market request) {
        var before = audit.snapshot("markets", id);
        require(markets.updateMarket(id, request));
        audit.record("MARKET", "UPDATED", id, null, before, audit.snapshot("markets", id));
    }

    /** @param id mercado que se borra. */
    @Transactional
    @DeleteMapping("/markets/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteMarket(@PathVariable long id) {
        var before = audit.snapshot("markets", id);
        require(markets.deleteMarket(id));
        audit.record("MARKET", "DELETED", id, null, before, null);
    }

    /** @param found si existía; si no, error 404. */
    private static void require(boolean found) {
        if (!found) {
            throw missing();
        }
    }

    /** @return error 404. */
    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "No existe.");
    }
}
