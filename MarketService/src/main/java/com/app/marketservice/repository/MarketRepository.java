package com.app.marketservice.repository;

import com.app.marketservice.dto.Requests;
import com.app.marketservice.model.Delivery;
import com.app.marketservice.model.Market;
import com.app.marketservice.model.MarketSummary;
import com.app.marketservice.model.Zone;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MarketRepository {

    static final int pageSize = 50;

    private final JdbcClient jdbc;

    MarketRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param page número de página.
     * @return las zonas.
     */
    public List<Zone> zones(int page) {
        return jdbc.sql("SELECT * FROM zones ORDER BY id LIMIT ? OFFSET ?")
                .params(pageSize, offset(page)).query(Zone.class).list();
    }

    /**
     * @param zone datos; sin tarifas usa 2 km incluidos y $7 por km.
     * @return el id nuevo.
     */
    public long createZone(Requests.Zone zone) {
        return jdbc.sql("""
                INSERT INTO zones (name, delivery_fee, included_km, fee_per_km)
                VALUES (?, ?, COALESCE(CAST(? AS NUMERIC), 2), COALESCE(CAST(? AS NUMERIC), 7)) RETURNING id""")
                .params(zone.name().strip(), zone.deliveryFee(), zone.includedKm(), zone.feePerKm())
                .query(Long.class).single();
    }

    /**
     * @param id zona.
     * @param zone datos.
     * @return true si existía.
     */
    public boolean updateZone(long id, Requests.Zone zone) {
        return jdbc.sql("""
                UPDATE zones SET name = ?, delivery_fee = ?,
                    included_km = COALESCE(CAST(? AS NUMERIC), included_km),
                    fee_per_km = COALESCE(CAST(? AS NUMERIC), fee_per_km)
                WHERE id = ?""")
                .params(zone.name().strip(), zone.deliveryFee(), zone.includedKm(), zone.feePerKm(), id)
                .update() == 1;
    }

    /**
     * @param id zona.
     * @return true si se borró.
     */
    public boolean deleteZone(long id) {
        return jdbc.sql("DELETE FROM zones WHERE id = ?").param(id).update() == 1;
    }

    /**
     * @param zoneId zona, o null.
     * @param page número de página.
     * @return los mercados.
     */
    public List<Market> markets(Long zoneId, int page) {
        return jdbc.sql("""
                SELECT * FROM markets WHERE CAST(:zone AS BIGINT) IS NULL OR zone_id = :zone
                ORDER BY id LIMIT :size OFFSET :offset""")
                .param("zone", zoneId).param("size", pageSize).param("offset", offset(page))
                .query(MarketRepository::toMarket).list();
    }

    /**
     * @param id mercado.
     * @return el mercado, si existe.
     */
    public Optional<Market> market(long id) {
        return jdbc.sql("SELECT * FROM markets WHERE id = ?").param(id).query(MarketRepository::toMarket).optional();
    }

    /**
     * @param market datos.
     * @return el id nuevo.
     */
    public long createMarket(Requests.Market market) {
        return jdbc.sql("""
                INSERT INTO markets (zone_id, name, address, latitude, longitude, photos)
                VALUES (?, ?, ?, ?, ?, COALESCE(CAST(? AS TEXT[]), '{}')) RETURNING id""")
                .params(market.zoneId(), market.name().strip(), market.address().strip(), market.latitude(),
                        market.longitude(), array(market.photos()))
                .query(Long.class).single();
    }

    /**
     * @param id mercado.
     * @param market datos.
     * @return true si existía.
     */
    public boolean updateMarket(long id, Requests.Market market) {
        return jdbc.sql("""
                UPDATE markets SET zone_id = ?, name = ?, address = ?, latitude = ?, longitude = ?,
                    photos = COALESCE(CAST(? AS TEXT[]), photos) WHERE id = ?""")
                .params(market.zoneId(), market.name().strip(), market.address().strip(), market.latitude(),
                        market.longitude(), array(market.photos()), id)
                .update() == 1;
    }

    /**
     * @param id mercado.
     * @return true si se borró.
     */
    public boolean deleteMarket(long id) {
        return jdbc.sql("DELETE FROM markets WHERE id = ?").param(id).update() == 1;
    }

    /**
     * @param marketId mercado.
     * @return tarifas de su zona y su ubicación.
     */
    public Optional<Delivery> delivery(long marketId) {
        return jdbc.sql("""
                SELECT z.delivery_fee, z.included_km, z.fee_per_km, m.latitude, m.longitude
                FROM markets m JOIN zones z ON z.id = m.zone_id WHERE m.id = ?""")
                .param(marketId).query(Delivery.class).optional();
    }

    /**
     * @param zoneId zona.
     * @return true si existe.
     */
    public boolean zoneExists(long zoneId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM zones WHERE id = ?)")
                .param(zoneId).query(Boolean.class).single();
    }

    /**
     * @param zoneId zona.
     * @return el resumen de sus mercados.
     */
    public List<MarketSummary> summaries(long zoneId) {
        return jdbc.sql("SELECT id FROM markets WHERE zone_id = ? ORDER BY id")
                .param(zoneId).query(Long.class).list().stream()
                .flatMap(id -> summary(id).stream())
                .toList();
    }

    /**
     * @param marketId mercado.
     * @return nombre, dirección y locales.
     */
    public Optional<MarketSummary> summary(long marketId) {
        return market(marketId).map(found -> new MarketSummary(found.id(), found.name(), found.address(),
                jdbc.sql("SELECT id, name, number FROM stalls WHERE market_id = ? ORDER BY id")
                        .param(marketId).query(MarketSummary.Spot.class).list()));
    }

    /**
     * @param keys claves de imágenes.
     * @return las que usa algún local o mercado.
     */
    public List<String> usedImages(Collection<String> keys) {
        return keys.stream()
                .filter(key -> jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM stalls
                                       WHERE right(image_url, :size) = :end OR right(image_url2, :size) = :end)
                            OR EXISTS (SELECT 1 FROM markets, unnest(photos) AS photo
                                       WHERE right(photo, :size) = :end)""")
                        .param("size", key.length() + 1).param("end", "/" + key).query(Boolean.class).single())
                .toList();
    }

    /**
     * @param row fila.
     * @param index posición.
     * @return el mercado.
     */
    private static Market toMarket(ResultSet row, int index) throws SQLException {
        return new Market(row.getLong("id"), row.getLong("zone_id"), row.getString("name"), row.getString("address"),
                row.getObject("latitude", Double.class), row.getObject("longitude", Double.class),
                List.of((String[]) row.getArray("photos").getArray()));
    }

    /**
     * @param photos lista, o null.
     * @return arreglo, o null.
     */
    private static String[] array(List<String> photos) {
        return photos == null ? null : photos.toArray(String[]::new);
    }

    /**
     * @param page número de página.
     * @return cuántas filas saltar.
     */
    static long offset(int page) {
        return (long) Math.max(0, page) * pageSize;
    }
}
