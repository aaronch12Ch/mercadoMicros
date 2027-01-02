package com.app.deliveryservice.repository;

import com.app.deliveryservice.model.Availability;
import com.app.deliveryservice.model.Point;
import java.util.Optional;

public interface TrackingStore {

    /**
     * @param courierId repartidor.
     * @param availability disponibilidad.
     */
    void setAvailability(long courierId, Availability availability);

    /**
     * @param courierId repartidor.
     * @return su disponibilidad.
     */
    Availability availability(long courierId);

    /**
     * Guarda la posición y la agrega al recorrido.
     * Guarda la posición actual y la agrega al recorrido.
     * @param orderId pedido.
     * @param courierId repartidor.
     * @param point posición.
     */
    void record(long orderId, long courierId, Point point);

    /**
     * @param orderId pedido.
     * @param courierId repartidor.
     * @return la última posición.
     */
    Optional<Point> current(long orderId, long courierId);
}
