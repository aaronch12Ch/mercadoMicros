package com.app.catalogservice.controller;

import com.app.catalogservice.event.AuditOutbox;
import org.springframework.transaction.annotation.Transactional;
import com.app.catalogservice.dto.Requests;
import com.app.catalogservice.exception.ApiException;
import com.app.catalogservice.model.Category;
import com.app.catalogservice.model.Product;
import com.app.catalogservice.repository.CatalogRepository;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    private final AuditOutbox audit;
    private final CatalogRepository catalog;

    CatalogController(CatalogRepository catalog,
            AuditOutbox audit) {
        this.audit = audit;
        this.catalog = catalog;
    }

    /** @return las categorías. */
    @GetMapping("/categories")
    List<Category> categories() {
        return catalog.categories();
    }

    /**
     * @param request nombre.
     * @return el id nuevo.
     */
    @Transactional
    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createCategory(@Valid @RequestBody Requests.Category request) {
        long id = catalog.createCategory(request);
        audit.record("CATEGORY", "CREATED", id, null, null, audit.snapshot("categories", id));
        return Map.of("id", id);
    }

    /**
     * @param id categoría.
     * @param request datos nuevos.
     */
    @Transactional
    @PutMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateCategory(@PathVariable long id, @Valid @RequestBody Requests.Category request) {
        var before = audit.snapshot("categories", id);
        require(catalog.updateCategory(id, request));
        audit.record("CATEGORY", "UPDATED", id, null, before, audit.snapshot("categories", id));
    }

    /** @param id categoría que se borra. */
    @Transactional
    @DeleteMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(@PathVariable long id) {
        var before = audit.snapshot("categories", id);
        require(catalog.deleteCategory(id));
        audit.record("CATEGORY", "DELETED", id, null, before, null);
    }

    /**
     * @param page número de página.
     * @return los productos.
     */
    @GetMapping("/products")
    List<Product> products(@RequestParam(defaultValue = "0") int page) {
        return catalog.products(page);
    }

    /**
     * @param request datos del producto.
     * @return el id nuevo.
     */
    @Transactional
    @PostMapping("/products")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createProduct(@Valid @RequestBody Requests.Product request) {
        long id = catalog.createProduct(request);
        audit.record("PRODUCT", "CREATED", id, null, null, audit.snapshot("products", id));
        return Map.of("id", id);
    }

    /**
     * @param id producto.
     * @param request datos nuevos.
     */
    @Transactional
    @PutMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateProduct(@PathVariable long id, @Valid @RequestBody Requests.Product request) {
        var before = audit.snapshot("products", id);
        require(catalog.updateProduct(id, request));
        audit.record("PRODUCT", "UPDATED", id, null, before, audit.snapshot("products", id));
    }

    /** @param id producto que se borra. */
    @Transactional
    @DeleteMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteProduct(@PathVariable long id) {
        var before = audit.snapshot("products", id);
        require(catalog.deleteProduct(id));
        audit.record("PRODUCT", "DELETED", id, null, before, null);
    }

    /** @param found si existía; si no, error 404. */
    private static void require(boolean found) {
        if (!found) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No existe.");
        }
    }
}
