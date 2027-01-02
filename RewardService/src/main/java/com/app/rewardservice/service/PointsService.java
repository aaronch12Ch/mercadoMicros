package com.app.rewardservice.service;

import com.app.rewardservice.dto.Requests;
import com.app.rewardservice.dto.Responses;
import com.app.rewardservice.event.OrderEvent;
import com.app.rewardservice.exception.ApiException;
import com.app.rewardservice.model.Balance;
import com.app.rewardservice.repository.RewardRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PointsService {

    private static final Logger log = LoggerFactory.getLogger(PointsService.class);

    private final RewardRepository rewards;

    PointsService(RewardRepository rewards) {
        this.rewards = rewards;
    }

    /**
     * @param clientId cliente.
     * @param page número de página.
     * @return sus puntos.
     */
    public List<Balance> balances(long clientId, int page) {
        return rewards.balances(clientId, page);
    }

    /**
     * @param request pedido, premio y compra por local.
     * @return el descuento; error 409 si no se puede usar.
     */
    @Transactional
    public Responses.Redemption redeem(Requests.Redemption request) {
        rewards.lockOrder(request.orderId());
        if (rewards.cancelled(request.orderId())) {
            throw conflict("El pedido ya se canceló.");
        }
        var reward = rewards.reward(request.rewardId())
                .filter(found -> found.active() && rewards.program(found.stallId()).orElseThrow().active())
                .orElseThrow(() -> conflict("Ese premio ya no está disponible."));
        var amount = request.stalls().stream()
                .filter(stall -> stall.stallId() == reward.stallId())
                .map(Requests.StallAmount::amount)
                .findFirst()
                .orElseThrow(() -> conflict("El premio es de un local que no está en tu carrito."));
        if (!rewards.spend(request.clientId(), reward.stallId(), request.orderId(), reward.pointsCost())) {
            throw conflict("No te alcanzan los puntos.");
        }
        return new Responses.Redemption(reward.stallId(), reward.discount().min(amount));
    }

    /**
     * Suma o devuelve puntos según el aviso del pedido.
     * Puede llegar repetido: cada aviso se aplica una sola vez.
     * @param event aviso.
     */
    @Transactional
    public void apply(OrderEvent event) {
        if (!rewards.firstTime(event.eventId())) {
            return;
        }
        rewards.lockOrder(event.orderId());
        switch (event.type()) {
            case DELIVERED -> event.stalls().forEach(stall -> earn(event, stall));
            case REDEMPTION_CANCELLED -> {
                rewards.markCancelled(event.orderId());
                rewards.giveBack(event.orderId());
            }
        }
        log.info("event=order_event_applied type={} orderId={}", event.type(), event.orderId());
    }

    /**
     * @param event aviso de entrega.
     * @param stall cuánto se pagó en un local.
     */
    private void earn(OrderEvent event, OrderEvent.StallAmount stall) {
        rewards.program(stall.stallId()).filter(program -> program.active()).ifPresent(program -> {
            int points = stall.amount().divide(program.pesosPerPoint(), 0, RoundingMode.DOWN)
                    .max(BigDecimal.ZERO).intValueExact();
            if (points > 0) {
                rewards.earn(event.clientId(), stall.stallId(), event.orderId(), points);
            }
        });
    }

    /**
     * @param message motivo.
     * @return error 409.
     */
    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }
}
