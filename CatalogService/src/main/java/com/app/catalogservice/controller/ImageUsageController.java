package com.app.catalogservice.controller;

import com.app.catalogservice.repository.CatalogRepository;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** MediaService pregunta antes de borrar una imagen. */
@RestController
public class ImageUsageController {

    private final CatalogRepository data;

    ImageUsageController(CatalogRepository data) {
        this.data = data;
    }

    /**
     * @param keys imágenes por borrar.
     * @return las que algún producto usa.
     */
    @PostMapping("/internal/images/used")
    @PreAuthorize("hasRole('SERVICE')")
    List<String> used(@RequestBody List<String> keys) {
        return data.usedImages(keys);
    }
}
