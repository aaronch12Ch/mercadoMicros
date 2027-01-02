package com.app.orderservice.event;

public interface EventBus {

    /**
     * Publica un aviso; termina sin error solo si quedó recibido.
     * Termina sin error solo si el mensaje quedó recibido.
     * @param type tipo de aviso.
     * @param payload contenido en JSON.
     */
    void publish(String type, String payload);
}
