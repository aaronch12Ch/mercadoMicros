package com.app.orderservice.controller;

import com.app.orderservice.dto.Requests;
import com.app.orderservice.dto.Responses;
import com.app.orderservice.exception.ApiException;
import com.app.orderservice.service.CheckoutService;
import com.app.orderservice.service.OrderService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final CheckoutService checkout;
    private final OrderService orders;

    OrderController(CheckoutService checkout, OrderService orders) {
        this.checkout = checkout;
        this.orders = orders;
    }

    /**
     * Crea un pedido.
     * @param request carrito y entrega.
     * @param token cliente.
     * @return el pedido creado.
     */
    @PostMapping
    @PreAuthorize("hasRole('CLIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    Responses.Order place(@Valid @RequestBody Requests.Order request, @AuthenticationPrincipal Jwt token) {
        return checkout.place(id(token), request);
    }

    /**
     * @param page número de página.
     * @param user quién pregunta.
     * @return sus pedidos; todos si es administrador.
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
    List<Responses.Order> list(@RequestParam(defaultValue = "0") int page, Authentication user) {
        return orders.list(id((Jwt) user.getPrincipal()), isAdministrator(user), page);
    }

    /**
     * @param orderId pedido.
     * @param user quién pregunta.
     * @return el pedido.
     */
    @GetMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
    Responses.Order get(@PathVariable long orderId, Authentication user) {
        return orders.get(id((Jwt) user.getPrincipal()), isAdministrator(user), orderId);
    }

    /**
     * El cliente sigue con el resto tras un rechazo.
     * @param orderId pedido.
     * @param token cliente.
     * @return el pedido actualizado.
     */
    @PostMapping("/{orderId}/continue")
    @PreAuthorize("hasRole('CLIENT')")
    Responses.Order carryOn(@PathVariable long orderId, @AuthenticationPrincipal Jwt token) {
        return orders.carryOn(id(token), orderId);
    }

    /**
     * @param orderId pedido.
     * @param request motivo; obligatorio para el administrador.
     * @param user quién cancela.
     * @return el pedido cancelado.
     */
    @PostMapping("/{orderId}/cancel")
    @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
    Responses.Order cancel(@PathVariable long orderId, @RequestBody(required = false) Requests.Reason request,
            Authentication user) {
        boolean administrator = isAdministrator(user);
        var reason = request == null || request.reason() == null ? "" : request.reason().strip();
        if (reason.length() > 255 || administrator && reason.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Escribe un motivo de hasta 255 caracteres.");
        }
        return orders.cancel(id((Jwt) user.getPrincipal()), administrator, orderId,
                reason.isEmpty() ? "Cancelado por el cliente." : reason);
    }

    /**
     * @param token sesión.
     * @return el id del usuario.
     */
    private static long id(Jwt token) {
        return Long.parseLong(token.getSubject());
    }

    /**
     * @param user autenticación.
     * @return true si es administrador.
     */
    private static boolean isAdministrator(Authentication user) {
        return user.getAuthorities().stream().anyMatch(role -> "ROLE_ADMIN".equals(role.getAuthority()));
    }
}
