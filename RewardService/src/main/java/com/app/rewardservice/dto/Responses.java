package com.app.rewardservice.dto;

import com.app.rewardservice.model.Reward;
import java.math.BigDecimal;
import java.util.List;

public final class Responses {

    private Responses() {
    }

    public record Program(long stallId, BigDecimal pesosPerPoint, boolean active, List<Reward> rewards) {
    }

    public record Redemption(long stallId, BigDecimal discount) {
    }
}
