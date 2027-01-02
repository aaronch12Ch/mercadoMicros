package com.app.orderservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Envío de la zona más un extra por cada kilómetro, empezado, pasados los incluidos. La distancia es en línea recta.
 * La web hace la misma cuenta para mostrarla: core/DeliveryFee.ts.
 */
final class DeliveryFee {

    private static final double earthKm = 6371;

    private DeliveryFee() {
    }

    /**
     * @param market mercado y sus tarifas.
     * @param latitude destino, o null.
     * @param longitude destino, o null.
     * @return lo que cuesta el envío.
     */
    static BigDecimal of(Shop.Market market, Double latitude, Double longitude) {
        if (market.latitude() == null || market.longitude() == null || market.feePerKm() == null
                || market.includedKm() == null || latitude == null || longitude == null) {
            return market.deliveryFee();
        }
        // A décimas, para que un error de redondeo no cobre un kilómetro de más.
        double distance = Math.round(kilometers(market.latitude(), market.longitude(), latitude, longitude) * 10) / 10.0;
        long extra = (long) Math.ceil(Math.max(0, distance - market.includedKm().doubleValue()));
        return market.deliveryFee().add(market.feePerKm().multiply(BigDecimal.valueOf(extra)))
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * @param fromLatitude latitud de origen.
     * @param fromLongitude longitud de origen.
     * @param toLatitude latitud de destino.
     * @param toLongitude longitud de destino.
     * @return distancia en línea recta, en km.
     */
    static double kilometers(double fromLatitude, double fromLongitude, double toLatitude, double toLongitude) {
        double latitude = Math.toRadians(toLatitude - fromLatitude);
        double longitude = Math.toRadians(toLongitude - fromLongitude);
        double half = Math.pow(Math.sin(latitude / 2), 2) + Math.cos(Math.toRadians(fromLatitude))
                * Math.cos(Math.toRadians(toLatitude)) * Math.pow(Math.sin(longitude / 2), 2);
        return 2 * earthKm * Math.asin(Math.sqrt(half));
    }
}
