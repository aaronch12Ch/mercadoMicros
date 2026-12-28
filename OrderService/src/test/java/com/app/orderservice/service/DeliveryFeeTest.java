package com.app.orderservice.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DeliveryFeeTest {

    private final Shop.Market market = new Shop.Market(new BigDecimal("25.00"), List.of(), new BigDecimal("2.00"),
            new BigDecimal("7.00"), 19.4, -99.1);

    @Test
    void readsWhatTheMarketServiceAnswers() {
        var json = JsonMapper.builder().build().readValue("""
                {"deliveryFee":25,"includedKm":2,"feePerKm":7,"latitude":19.4,"longitude":-99.1,"stalls":[]}""",
                Shop.Market.class);
        assertThat(DeliveryFee.of(json, 19.436, -99.1)).isEqualByComparingTo("39");
    }

    @Test
    void chargesOnlyTheZoneFeeNearby() {
        assertThat(DeliveryFee.of(market, 19.41, -99.1)).isEqualByComparingTo("25");
    }

    @Test
    void addsEveryStartedKilometerPastTheIncludedOnes() {
        // 0.036 grados de latitud son unos 4 km; 0.031, unos 3.4 km.
        assertThat(DeliveryFee.of(market, 19.436, -99.1)).isEqualByComparingTo("39");
        assertThat(DeliveryFee.of(market, 19.431, -99.1)).isEqualByComparingTo("39");
    }

    @Test
    void keepsTheZoneFeeWhenTheMarketHasNoLocation() {
        var unplaced = new Shop.Market(new BigDecimal("25.00"), List.of());
        assertThat(DeliveryFee.of(unplaced, 20.0, -99.1)).isEqualByComparingTo("25");
    }
}
