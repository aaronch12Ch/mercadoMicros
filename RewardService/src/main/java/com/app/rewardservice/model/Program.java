package com.app.rewardservice.model;

import java.math.BigDecimal;

public record Program(long stallId, BigDecimal pesosPerPoint, boolean active) {
}
