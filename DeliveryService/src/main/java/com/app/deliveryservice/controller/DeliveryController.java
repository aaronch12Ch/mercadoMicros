package com.app.deliveryservice.controller;

import com.app.deliveryservice.dto.Requests;
import com.app.deliveryservice.dto.Responses;
import com.app.deliveryservice.model.Availability;
import com.app.deliveryservice.model.Point;
import com.app.deliveryservice.service.DeliveryService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/deliveries")
public class DeliveryController {

    private final DeliveryService deliveries;

    DeliveryController(DeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @GetMapping("/availability")
    @PreAuthorize("hasRole('COURIER')")
    Availability availability(@AuthenticationPrincipal Jwt token) {
        return deliveries.availability(id(token));
    }

    @PutMapping("/availability")
    @PreAuthorize("hasRole('COURIER')")
    Availability setAvailability(@Valid @RequestBody Requests.Availability request,
            @AuthenticationPrincipal Jwt token) {
        return deliveries.setAvailability(id(token), request);
    }

    @GetMapping("/available")
    @PreAuthorize("hasRole('COURIER')")
    List<Responses.Available> available(@AuthenticationPrincipal Jwt token) {
        return deliveries.available(id(token));
    }

    @GetMapping("/current")
    @PreAuthorize("hasRole('COURIER')")
    Responses.Current current(@AuthenticationPrincipal Jwt token) {
        return deliveries.current(id(token));
    }

    @PostMapping("/{orderId}/take")
    @PreAuthorize("hasRole('COURIER')")
    Responses.Current take(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        return deliveries.take(id(token), orderId);
    }

    @PostMapping("/{orderId}/release")
    @PreAuthorize("hasRole('COURIER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void release(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        deliveries.release(id(token), orderId);
    }

    @PostMapping("/{orderId}/pickup")
    @PreAuthorize("hasRole('COURIER')")
    Responses.Current pickUp(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        return deliveries.pickUp(id(token), orderId);
    }

    @PostMapping("/{orderId}/complete")
    @PreAuthorize("hasRole('COURIER')")
    Responses.Current complete(@PathVariable long orderId, @Valid @RequestBody Requests.Code request,
            @AuthenticationPrincipal Jwt token) {
        return deliveries.complete(id(token), orderId, request.code());
    }

    @PostMapping("/{orderId}/location")
    @PreAuthorize("hasRole('COURIER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void move(@PathVariable long orderId, @Valid @RequestBody Requests.Location location,
            @AuthenticationPrincipal Jwt token) {
        deliveries.move(id(token), orderId, location);
    }

    @GetMapping("/{orderId}/location")
    @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
    Point locate(@PathVariable long orderId, Authentication user) {
        boolean administrator = user.getAuthorities().stream()
                .anyMatch(role -> "ROLE_ADMIN".equals(role.getAuthority()));
        return deliveries.locate(id((Jwt) user.getPrincipal()), administrator, orderId);
    }

    private static long id(Jwt token) {
        return Long.parseLong(token.getSubject());
    }
}
