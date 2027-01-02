package com.app.catalogservice.controller;

import com.app.catalogservice.model.Offer;
import com.app.catalogservice.repository.CatalogRepository;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** OrderService toma de aquí el precio que se cobra. */
@RestController
public class InternalOfferController {

    private final CatalogRepository catalog;

    InternalOfferController(CatalogRepository catalog) {
        this.catalog = catalog;
    }

    /**
     * @param ids productos de local.
     * @return sus precios y existencia.
     */
    @PostMapping("/internal/offers")
    @PreAuthorize("hasRole('SERVICE')")
    List<Offer> offers(@RequestBody List<Long> ids) {
        return catalog.offersById(ids);
    }
}
