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

    /** @return la cuenta a la que se transfiere. */
    @GetMapping("/api/v1/payment-account")
    @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
    PaymentRepository.Account account() {
        return payments.account();
    }

    /**
     * Guarda la cuenta de cobro.
     * @param request CLABE, banco y titular.
     * @param token administrador.
     */
    @PutMapping("/api/v1/payment-account")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveAccount(@Valid @RequestBody Requests.Account request, @AuthenticationPrincipal Jwt token) {
        payments.saveAccount(id(token), new PaymentRepository.Account(request.clabe(), request.bank().strip(),
                request.holder().strip()));
    }

    /**
     * El cliente avisa que ya transfirió.
     * @param orderId pedido.
     * @param token cliente.
     * @return el pedido.
     */
    @PostMapping("/api/v1/orders/{orderId}/payment-report")
    @PreAuthorize("hasRole('CLIENT')")
    Responses.Order report(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        return payments.report(id(token), orderId);
    }

    /**
     * El administrador confirma el pago.
     * @param orderId pedido.
     * @param token administrador.
     * @return el pedido.
     */
    @PostMapping("/api/v1/orders/{orderId}/payment-confirmation")
    @PreAuthorize("hasRole('ADMIN')")
    Responses.Order confirm(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        return payments.confirm(id(token), orderId);
    }

    /** @return lo que se debe a cada local y su cuota. */
    @GetMapping("/api/v1/settlements")
    @PreAuthorize("hasRole('ADMIN')")
    List<PaymentRepository.Stall> stalls() {
        return payments.stalls();
    }

    /**
     * Anota un depósito a un local.
     * @param stallId local.
     * @param request monto depositado.
     */
    @PostMapping("/api/v1/settlements/{stallId}/deposit")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deposit(@PathVariable long stallId, @Valid @RequestBody Requests.Amount request) {
        payments.deposit(stallId, request.amount());
    }

    /** @return lo que se debe a cada repartidor. */
    @GetMapping("/api/v1/settlements/couriers")
    @PreAuthorize("hasRole('ADMIN')")
    List<PaymentRepository.Courier> couriers() {
        return payments.couriers();
    }

    /**
     * Anota un depósito a un repartidor.
     * @param courierId repartidor.
     * @param request monto.
     */
    @PostMapping("/api/v1/settlements/couriers/{courierId}/deposit")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void depositToCourier(@PathVariable long courierId, @Valid @RequestBody Requests.Amount request) {
        payments.depositToCourier(courierId, request.amount());
    }

    /**
     * Cambia la cuota mensual de un local.
     * @param stallId local.
     * @param request monto.
     */
    @PutMapping("/api/v1/settlements/{stallId}/fee")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setFee(@PathVariable long stallId, @Valid @RequestBody Requests.Amount request) {
        payments.setFee(stallId, request.amount());
    }

    /**
     * Marca pagada la cuota del mes.
     * @param stallId local.
     * @param token administrador.
     */
    @PostMapping("/api/v1/settlements/{stallId}/fee-payment")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void payFee(@PathVariable long stallId, @AuthenticationPrincipal Jwt token) {
        payments.payFee(id(token), stallId);
    }

    /**
     * @param token sesión.
     * @return el id del usuario.
     */
    private static long id(Jwt token) {
        return Long.parseLong(token.getSubject());
    }
}
