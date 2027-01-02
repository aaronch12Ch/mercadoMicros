package com.app.catalogservice.repository;

import com.app.catalogservice.dto.Requests;
import com.app.catalogservice.model.Category;
import com.app.catalogservice.model.Offer;
import com.app.catalogservice.model.Product;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CatalogRepository {

    private static final int pageSize = 50;
    private static final String offers = """
            SELECT s.id, s.stall_id, s.product_id, p.name AS product_name, p.category_id, p.unit, p.image_url,
                s.quality, s.price, s.available, s.version
            FROM stall_products s JOIN products p ON p.id = s.product_id
            """;

    private final JdbcClient jdbc;

    CatalogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return las categorías por nombre. */
    public List<Category> categories() {
        return jdbc.sql("SELECT * FROM categories ORDER BY name").query(Category.class).list();
    }

    /**
     * @param category datos.
     * @return el id nuevo.
     */
    public long createCategory(Requests.Category category) {
        return jdbc.sql("INSERT INTO categories (name) VALUES (?) RETURNING id")
                .param(category.name().strip()).query(Long.class).single();
    }

    /**
     * @param id categoría.
     * @param category datos.
     * @return true si existía.
     */
    public boolean updateCategory(long id, Requests.Category category) {
        return jdbc.sql("UPDATE categories SET name = ? WHERE id = ?")
                .params(category.name().strip(), id).update() == 1;
    }

    /**
     * @param id categoría.
     * @return true si se borró.
     */
    public boolean deleteCategory(long id) {
        return jdbc.sql("DELETE FROM categories WHERE id = ?").param(id).update() == 1;
    }

    /**
     * @param page número de página.
     * @return 50 productos por nombre.
     */
    public List<Product> products(int page) {
        return jdbc.sql("SELECT * FROM products ORDER BY name LIMIT ? OFFSET ?")
                .params(pageSize, offset(page)).query(Product.class).list();
    }

    /**
     * @param product datos.
     * @return el id nuevo.
     */
    public long createProduct(Requests.Product product) {
        return jdbc.sql("INSERT INTO products (category_id, name, unit, image_url) VALUES (?, ?, ?, ?) RETURNING id")
                .params(product.categoryId(), product.name().strip(), product.unit().name(), product.imageUrl())
                .query(Long.class).single();
    }

    /**
     * @param id producto.
     * @param product datos.
     * @return true si existía.
     */
    public boolean updateProduct(long id, Requests.Product product) {
        return jdbc.sql("UPDATE products SET category_id = ?, name = ?, unit = ?, image_url = ? WHERE id = ?")
                .params(product.categoryId(), product.name().strip(), product.unit().name(), product.imageUrl(), id)
                .update() == 1;
    }

    /**
     * @param id producto.
     * @return true si se borró.
     */
    public boolean deleteProduct(long id) {
        return jdbc.sql("DELETE FROM products WHERE id = ?").param(id).update() == 1;
    }

    /**
     * @param stallIds locales.
     * @param page número de página.
     * @return sus ofertas.
     */
    public List<Offer> offersOfStalls(Collection<Long> stallIds, int page) {
        if (stallIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(offers + "WHERE s.stall_id IN (:stalls) "
                        + "ORDER BY p.name, s.quality, s.price, s.id LIMIT :size OFFSET :offset")
                .param("stalls", stallIds).param("size", pageSize).param("offset", offset(page))
                .query(Offer.class).list();
    }

    /**
     * @param id oferta.
     * @return la oferta, si existe.
     */
    public Optional<Offer> offer(long id) {
        return jdbc.sql(offers + "WHERE s.id = ?").param(id).query(Offer.class).optional();
    }

    /**
     * @param ids ofertas.
     * @return las que existen.
     */
    public List<Offer> offersById(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(offers + "WHERE s.id IN (:ids)").param("ids", ids).query(Offer.class).list();
    }

    /**
     * @param stallId local.
     * @param offer producto, calidad y precio.
     * @return el id nuevo.
     */
    public long createOffer(long stallId, Requests.Offer offer) {
        return jdbc.sql("""
                INSERT INTO stall_products (stall_id, product_id, quality, price, available)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(stallId, offer.productId(), offer.quality().name(), offer.price(),
                        !Boolean.FALSE.equals(offer.available()))
                .query(Long.class).single();
    }

    /**
     * Falso si alguien más guardó después de que se leyó esa versión.
     * @param id oferta.
     * @param change precio, existencia y versión leída.
     * @return false si alguien guardó antes.
     */
    public boolean updateOffer(long id, Requests.OfferChange change) {
        return jdbc.sql("""
                UPDATE stall_products SET price = ?, available = ?, version = version + 1, updated_at = now()
                WHERE id = ? AND version = ?""")
                .params(change.price(), change.available(), id, change.version()).update() == 1;
    }

    /**
     * @param id oferta.
     * @return true si se borró.
     */
    public boolean deleteOffer(long id) {
        return jdbc.sql("DELETE FROM stall_products WHERE id = ?").param(id).update() == 1;
    }

    /**
     * De las claves recibidas, las que algún producto usa como imagen.
     * @param keys claves de imágenes.
     * @return las que algún producto usa.
     */
    public List<String> usedImages(Collection<String> keys) {
        return keys.stream()
                .filter(key -> jdbc.sql("SELECT EXISTS (SELECT 1 FROM products WHERE right(image_url, ?) = ?)")
                        .params(key.length() + 1, "/" + key).query(Boolean.class).single())
                .toList();
    }

    /**
     * @param page número de página.
     * @return cuántas filas saltar.
     */
    private static long offset(int page) {
        return (long) Math.max(0, page) * pageSize;
    }
}
