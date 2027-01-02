package com.app.authservice.service;

/** Donde quedan los archivos que prueban cada aceptación. */
public interface ConsentStorage {

    /**
     * Falso mientras no haya un bucket configurado: las aceptaciones esperan en la base.
     * @return true si hay dónde guardar.
     */
    boolean enabled();

    /**
     * Guarda un archivo.
     * @param key nombre.
     * @param content texto.
     */
    void put(String key, String content);
}
