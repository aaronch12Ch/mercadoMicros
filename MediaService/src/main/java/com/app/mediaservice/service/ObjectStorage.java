package com.app.mediaservice.service;

import java.io.InputStream;

public interface ObjectStorage {

    /**
     * @param key ruta.
     * @param contentType tipo.
     * @param content datos.
     * @param size tamaño.
     */
    void put(String key, String contentType, InputStream content, long size);

    /** @param key archivo que se borra. */
    void delete(String key);

    /**
     * @param key ruta.
     * @return el contenido.
     */
    byte[] get(String key);
}
