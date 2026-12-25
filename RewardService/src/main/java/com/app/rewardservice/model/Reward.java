package com.app.rewardservice.model;

import java.math.BigDecimal;

public record Reward(long id, long stallId, String name, int pointsCost, BigDecimal discount, boolean active) {
}
