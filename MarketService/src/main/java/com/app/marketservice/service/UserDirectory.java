package com.app.marketservice.service;

public interface UserDirectory {

    /**
     * @param userId usuario.
     * @return true si es trabajador.
     */
    boolean isWorker(long userId);
}
