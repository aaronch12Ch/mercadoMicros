package com.app.mediaservice.service;

import java.util.List;
import java.util.Set;

public interface UsageClient {

    /**
     * Falla si no puede preguntar a todos: ante la duda no se borra nada.
     * @param keys imágenes.
     * @return las que están en uso.
     */
    Set<String> used(List<String> keys);
}
