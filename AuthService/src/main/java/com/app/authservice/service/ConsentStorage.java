package com.app.authservice.service;

/** Donde quedan los archivos que prueban cada aceptación. */
public interface ConsentStorage {

    /** Falso mientras no haya un bucket configurado: las aceptaciones esperan en la base. */
    boolean enabled();

    void put(String key, String content);
}
