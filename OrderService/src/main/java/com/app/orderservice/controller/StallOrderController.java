package com.app.orderservice.controller;

import com.app.orderservice.dto.Requests;
import com.app.orderservice.dto.Responses;
import com.app.orderservice.service.OrderService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stall-orders")
@PreAuthorize("hasRole('WORKER')")
public class StallOrderController {

    private final OrderService orders;

    StallOrderController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping
    List<Responses.StallOrder> list(@RequestParam(defaultValue = "0") int page,
            @AuthenticationPrincipal Jwt token) {
        return orders.ofWorker(Long.parseLong(token.getSubject()), page);
    }

    @PostMapping("/{partId}/accept")
    Responses.StallOrder accept(@PathVariable long partId, @AuthenticationPrincipal Jwt token) {
        return orders.accept(Long.parseLong(token.getSubject()), partId);
    }

    @PostMapping("/{partId}/ready")
    Responses.StallOrder ready(@PathVariable long partId, @AuthenticationPrincipal Jwt token) {
        return orders.ready(Long.parseLong(token.getSubject()), partId);
    }

    @PostMapping("/{partId}/reject")
    Responses.StallOrder reject(@PathVariable long partId, @Valid @RequestBody Requests.Reason request,
            @AuthenticationPrincipal Jwt token) {
        return orders.reject(Long.parseLong(token.getSubject()), partId, request.reason());
    }
}
