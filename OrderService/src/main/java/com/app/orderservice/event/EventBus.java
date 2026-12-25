package com.app.orderservice.event;

public interface EventBus {

    /** Termina sin error solo si el mensaje quedó recibido. */
    void publish(String type, String payload);
}
