package com.app.orderservice.controller;

import com.app.orderservice.dto.Requests;
import com.app.orderservice.dto.Responses;
import com.app.orderservice.repository.PaymentRepository;
import com.app.orderservice.service.PaymentService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

    private final PaymentService payments;

    PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @GetMapping("/api/v1/payment-account")
    @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
    PaymentRepository.Account account() {
        return payments.account();
    }

    @PutMapping("/api/v1/payment-account")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveAccount(@Valid @RequestBody Requests.Account request, @AuthenticationPrincipal Jwt token) {
        payments.saveAccount(id(token), new PaymentRepository.Account(request.clabe(), request.bank().strip(),
                request.holder().strip()));
    }

    @PostMapping("/api/v1/orders/{orderId}/payment-report")
    @PreAuthorize("hasRole('CLIENT')")
    Responses.Order report(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        return payments.report(id(token), orderId);
    }

    @PostMapping("/api/v1/orders/{orderId}/payment-confirmation")
    @PreAuthorize("hasRole('ADMIN')")
    Responses.Order confirm(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        return payments.confirm(id(token), orderId);
    }

    @GetMapping("/api/v1/settlements")
    @PreAuthorize("hasRole('ADMIN')")
    List<PaymentRepository.Stall> stalls() {
        return payments.stalls();
    }

    @PostMapping("/api/v1/settlements/{stallId}/deposit")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deposit(@PathVariable long stallId, @Valid @RequestBody Requests.Amount request) {
        payments.deposit(stallId, request.amount());
    }

    @GetMapping("/api/v1/settlements/couriers")
    @PreAuthorize("hasRole('ADMIN')")
    List<PaymentRepository.Courier> couriers() {
        return payments.couriers();
    }

    @PostMapping("/api/v1/settlements/couriers/{courierId}/deposit")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void depositToCourier(@PathVariable long courierId, @Valid @RequestBody Requests.Amount request) {
        payments.depositToCourier(courierId, request.amount());
    }

    @PutMapping("/api/v1/settlements/{stallId}/fee")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setFee(@PathVariable long stallId, @Valid @RequestBody Requests.Amount request) {
        payments.setFee(stallId, request.amount());
    }

    @PostMapping("/api/v1/settlements/{stallId}/fee-payment")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void payFee(@PathVariable long stallId, @AuthenticationPrincipal Jwt token) {
        payments.payFee(id(token), stallId);
    }

    private static long id(Jwt token) {
        return Long.parseLong(token.getSubject());
    }
}
