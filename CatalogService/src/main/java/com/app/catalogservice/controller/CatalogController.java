package com.app.catalogservice.controller;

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

    private final CatalogRepository catalog;

    CatalogController(CatalogRepository catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/categories")
    List<Category> categories() {
        return catalog.categories();
    }

    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createCategory(@Valid @RequestBody Requests.Category request) {
        return Map.of("id", catalog.createCategory(request));
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateCategory(@PathVariable long id, @Valid @RequestBody Requests.Category request) {
        require(catalog.updateCategory(id, request));
    }

    @DeleteMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(@PathVariable long id) {
        require(catalog.deleteCategory(id));
    }

    @GetMapping("/products")
    List<Product> products(@RequestParam(defaultValue = "0") int page) {
        return catalog.products(page);
    }

    @PostMapping("/products")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> createProduct(@Valid @RequestBody Requests.Product request) {
        return Map.of("id", catalog.createProduct(request));
    }

    @PutMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateProduct(@PathVariable long id, @Valid @RequestBody Requests.Product request) {
        require(catalog.updateProduct(id, request));
    }

    @DeleteMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteProduct(@PathVariable long id) {
        require(catalog.deleteProduct(id));
    }

    private static void require(boolean found) {
        if (!found) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No existe.");
        }
    }
}
