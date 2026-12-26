package com.app.orderservice.service;

import java.math.BigDecimal;
import java.util.Map;

/** Lo que se le pide a RewardService al pagar con puntos. */
public interface Rewards {

    record Redemption(long stallId, BigDecimal discount) {
    }

    Redemption redeem(long orderId, long clientId, long rewardId, Map<Long, BigDecimal> stallAmounts);
}
