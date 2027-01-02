package com.app.auditservice.service;

import com.app.auditservice.model.Author;

public interface Authors {

    /**
     * Nunca falla: si no se puede saber el nombre, queda el id.
     * @param userId usuario.
     * @return su nombre y correo; nunca falla.
     */
    Author find(long userId);
}
