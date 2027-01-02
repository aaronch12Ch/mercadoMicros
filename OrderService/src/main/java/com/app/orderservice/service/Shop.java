package com.app.orderservice.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Lo que se le pregunta a catálogo y mercados. */
public interface Shop {

    record Offer(long id, long stallId, String productName, String unit, String quality, BigDecimal price,
            boolean available) {
    }

    record Stall(long id, boolean open) {
    }

    record Market(BigDecimal deliveryFee, List<Stall> stalls, BigDecimal includedKm, BigDecimal feePerKm,
            Double latitude, Double longitude) {

        /** Un mercado sin ubicación cobra solo el envío de su zona. */
        public Market(BigDecimal deliveryFee, List<Stall> stalls) {
            this(deliveryFee, stalls, null, null, null, null);
        }
    }

    /**
     * @param marketId mercado.
     * @return sus datos para pedir, si existe.
     */
    Optional<Market> market(long marketId);

    /**
     * Solo devuelve las ofertas que existen.
     * @param ids productos de local.
     * @return las ofertas que existen.
     */
    List<Offer> offers(List<Long> ids);

    /**
     * @param userId trabajador.
     * @return su local, si tiene.
     */
    Optional<Long> stallOf(long userId);
}
