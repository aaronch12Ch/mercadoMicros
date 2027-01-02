package com.app.rewardservice.controller;

import com.app.rewardservice.dto.Requests;
import com.app.rewardservice.dto.Responses;
import com.app.rewardservice.model.Balance;
import com.app.rewardservice.service.PointsService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PointsController {

    private final PointsService points;

    PointsController(PointsService points) {
        this.points = points;
    }

    /**
     * @param page número de página.
     * @param token cliente.
     * @return sus puntos en cada local.
     */
    @GetMapping("/api/v1/rewards/balances")
    @PreAuthorize("hasRole('CLIENT')")
    List<Balance> balances(@RequestParam(defaultValue = "0") int page, @AuthenticationPrincipal Jwt token) {
        return points.balances(Long.parseLong(token.getSubject()), page);
    }

    /**
     * @param request pedido, premio y compra por local.
     * @return el local y el descuento.
     */
    @PostMapping("/internal/redemptions")
    @PreAuthorize("hasRole('SERVICE')")
    Responses.Redemption redeem(@Valid @RequestBody Requests.Redemption request) {
        return points.redeem(request);
    }
}
