package com.app.marketservice.controller;

import com.app.marketservice.repository.MarketRepository;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** MediaService pregunta antes de borrar una imagen. */
@RestController
public class ImageUsageController {

    private final MarketRepository data;

    ImageUsageController(MarketRepository data) {
        this.data = data;
    }

    /**
     * @param keys imágenes por borrar.
     * @return las que algún mercado o local usa.
     */
    @PostMapping("/internal/images/used")
    @PreAuthorize("hasRole('SERVICE')")
    List<String> used(@RequestBody List<String> keys) {
        return data.usedImages(keys);
    }
}
