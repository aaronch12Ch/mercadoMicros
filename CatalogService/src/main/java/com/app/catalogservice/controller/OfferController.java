package com.app.catalogservice.controller;

import com.app.catalogservice.dto.Requests;
import com.app.catalogservice.model.Offer;
import com.app.catalogservice.model.PriceChange;
import com.app.catalogservice.service.OfferService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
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
public class OfferController {

    private final OfferService offers;

    OfferController(OfferService offers) {
        this.offers = offers;
    }

    @GetMapping("/stalls/{stallId}/products")
    List<Offer> ofStall(@PathVariable long stallId, @RequestParam(defaultValue = "0") int page) {
        return offers.ofStall(stallId, page);
    }

    @GetMapping("/markets/{marketId}/products")
    List<Offer> ofMarket(@PathVariable long marketId, @RequestParam(defaultValue = "0") int page) {
        return offers.ofMarket(marketId, page);
    }

    @GetMapping("/stalls/{stallId}/price-history")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    List<PriceChange> history(@PathVariable long stallId, @RequestParam(required = false) Long productId,
            @RequestParam(defaultValue = "0") int page, Authentication user) {
        return offers.history(actor(user), stallId, productId, page);
    }

    @PostMapping("/stalls/{stallId}/products")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    @ResponseStatus(HttpStatus.CREATED)
    Offer create(@PathVariable long stallId, @Valid @RequestBody Requests.Offer request, Authentication user) {
        return offers.create(actor(user), stallId, request);
    }

    @PutMapping("/stalls/{stallId}/products/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    Offer update(@PathVariable long stallId, @PathVariable long id,
            @Valid @RequestBody Requests.OfferChange request, Authentication user) {
        return offers.update(actor(user), stallId, id, request);
    }

    @DeleteMapping("/stalls/{stallId}/products/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long stallId, @PathVariable long id, Authentication user) {
        offers.delete(actor(user), stallId, id);
    }

    private static OfferService.Actor actor(Authentication user) {
        var token = (Jwt) user.getPrincipal();
        boolean administrator = user.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        return new OfferService.Actor(Long.parseLong(token.getSubject()), administrator);
    }
}
