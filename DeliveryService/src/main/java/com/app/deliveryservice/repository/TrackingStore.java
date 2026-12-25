package com.app.deliveryservice.repository;

import com.app.deliveryservice.model.Availability;
import com.app.deliveryservice.model.Point;
import java.util.Optional;

public interface TrackingStore {

    void setAvailability(long courierId, Availability availability);

    Availability availability(long courierId);

    /** Guarda la posición actual y la agrega al recorrido. */
    void record(long orderId, long courierId, Point point);

    Optional<Point> current(long orderId, long courierId);
}
