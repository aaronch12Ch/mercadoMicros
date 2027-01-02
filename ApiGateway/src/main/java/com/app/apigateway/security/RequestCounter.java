package com.app.apigateway.security;

public interface RequestCounter {

    /**
     * Cuenta una petición.
     * Cuenta una petición y devuelve cuántas lleva esa dirección en el minuto actual.
     * @param address IP.
     * @return cuántas lleva en el minuto actual.
     */
    long count(String address);
}
