package com.app.marketservice.repository;

import com.app.marketservice.dto.Requests;
import com.app.marketservice.model.Delivery;
import com.app.marketservice.model.Market;
import com.app.marketservice.model.MarketSummary;
import com.app.marketservice.model.Stall;
import com.app.marketservice.model.StallState;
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

    private static final int pageSize = 50;

    private final JdbcClient jdbc;

    MarketRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Zone> zones(int page) {
        return jdbc.sql("SELECT * FROM zones ORDER BY id LIMIT ? OFFSET ?")
                .params(pageSize, offset(page)).query(Zone.class).list();
    }

    public long createZone(Requests.Zone zone) {
        return jdbc.sql("""
                INSERT INTO zones (name, delivery_fee, included_km, fee_per_km)
                VALUES (?, ?, COALESCE(CAST(? AS NUMERIC), 2), COALESCE(CAST(? AS NUMERIC), 7)) RETURNING id""")
                .params(zone.name().strip(), zone.deliveryFee(), zone.includedKm(), zone.feePerKm())
                .query(Long.class).single();
    }

    public boolean updateZone(long id, Requests.Zone zone) {
        return jdbc.sql("""
                UPDATE zones SET name = ?, delivery_fee = ?,
                    included_km = COALESCE(CAST(? AS NUMERIC), included_km),
                    fee_per_km = COALESCE(CAST(? AS NUMERIC), fee_per_km)
                WHERE id = ?""")
                .params(zone.name().strip(), zone.deliveryFee(), zone.includedKm(), zone.feePerKm(), id)
                .update() == 1;
    }

    public boolean deleteZone(long id) {
        return jdbc.sql("DELETE FROM zones WHERE id = ?").param(id).update() == 1;
    }

    public List<Market> markets(Long zoneId, int page) {
        return jdbc.sql("""
                SELECT * FROM markets WHERE CAST(:zone AS BIGINT) IS NULL OR zone_id = :zone
                ORDER BY id LIMIT :size OFFSET :offset""")
                .param("zone", zoneId).param("size", pageSize).param("offset", offset(page))
                .query(MarketRepository::toMarket).list();
    }

    public Optional<Market> market(long id) {
        return jdbc.sql("SELECT * FROM markets WHERE id = ?").param(id).query(MarketRepository::toMarket).optional();
    }

    public long createMarket(Requests.Market market) {
        return jdbc.sql("""
                INSERT INTO markets (zone_id, name, address, latitude, longitude, photos)
                VALUES (?, ?, ?, ?, ?, COALESCE(CAST(? AS TEXT[]), '{}')) RETURNING id""")
                .params(market.zoneId(), market.name().strip(), market.address().strip(), market.latitude(),
                        market.longitude(), array(market.photos()))
                .query(Long.class).single();
    }

    public boolean updateMarket(long id, Requests.Market market) {
        return jdbc.sql("""
                UPDATE markets SET zone_id = ?, name = ?, address = ?, latitude = ?, longitude = ?,
                    photos = COALESCE(CAST(? AS TEXT[]), photos) WHERE id = ?""")
                .params(market.zoneId(), market.name().strip(), market.address().strip(), market.latitude(),
                        market.longitude(), array(market.photos()), id)
                .update() == 1;
    }

    public boolean deleteMarket(long id) {
        return jdbc.sql("DELETE FROM markets WHERE id = ?").param(id).update() == 1;
    }

    public List<Stall> stalls(Long marketId, int page, boolean includeHidden) {
        return jdbc.sql("""
                SELECT * FROM stalls
                WHERE (CAST(:market AS BIGINT) IS NULL OR market_id = :market) AND (:all OR authorized)
                ORDER BY id LIMIT :size OFFSET :offset""")
                .param("all", includeHidden).param("market", marketId).param("size", pageSize).param("offset", offset(page))
                .query(Stall.class).list();
    }

    public Optional<Stall> stall(long id) {
        return jdbc.sql("SELECT * FROM stalls WHERE id = ?").param(id).query(Stall.class).optional();
    }

    public long createStall(Requests.Stall stall) {
        return jdbc.sql("""
                INSERT INTO stalls (market_id, name, number, image_url, image_url2)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(stall.marketId(), stall.name().strip(), stall.number().strip(), stall.imageUrl(),
                        stall.imageUrl2())
                .query(Long.class).single();
    }

    /** Falso si alguien más guardó después de que se leyó esa versión. */
    public boolean updateStall(long id, Requests.Stall stall) {
        return jdbc.sql("""
                UPDATE stalls SET market_id = ?, name = ?, number = ?, image_url = ?, image_url2 = ?,
                    version = version + 1
                WHERE id = ? AND version = ?""")
                .params(stall.marketId(), stall.name().strip(), stall.number().strip(), stall.imageUrl(),
                        stall.imageUrl2(), id, stall.version())
                .update() == 1;
    }

    // Abrir o cerrar no cambia la versión: no debe estorbar a quien edita los datos.
    public void setOpen(long id, boolean open) {
        jdbc.sql("UPDATE stalls SET open = ? WHERE id = ?").params(open, id).update();
    }

    public void authorize(long id) {
        jdbc.sql("UPDATE stalls SET authorized = TRUE WHERE id = ?").param(id).update();
    }

    public boolean deleteStall(long id) {
        return jdbc.sql("DELETE FROM stalls WHERE id = ?").param(id).update() == 1;
    }

    public List<Long> members(long stallId) {
        return jdbc.sql("SELECT user_id FROM stall_members WHERE stall_id = ? ORDER BY user_id")
                .param(stallId).query(Long.class).list();
    }

    public void addMember(long stallId, long userId) {
        jdbc.sql("INSERT INTO stall_members (stall_id, user_id) VALUES (?, ?)").params(stallId, userId).update();
    }

    public boolean removeMember(long stallId, long userId) {
        return jdbc.sql("DELETE FROM stall_members WHERE stall_id = ? AND user_id = ?")
                .params(stallId, userId).update() == 1;
    }

    public Optional<Long> stallOf(long userId) {
        return jdbc.sql("SELECT stall_id FROM stall_members WHERE user_id = ?")
                .param(userId).query(Long.class).optional();
    }

    public List<Long> stallIds(long marketId) {
        return jdbc.sql("SELECT id FROM stalls WHERE market_id = ? ORDER BY id")
                .param(marketId).query(Long.class).list();
    }

    public Optional<Delivery> delivery(long marketId) {
        return jdbc.sql("""
                SELECT z.delivery_fee, z.included_km, z.fee_per_km, m.latitude, m.longitude
                FROM markets m JOIN zones z ON z.id = m.zone_id WHERE m.id = ?""")
                .param(marketId).query(Delivery.class).optional();
    }

    public List<StallState> stallStates(long marketId) {
        return jdbc.sql("SELECT id, open AND authorized AS open FROM stalls WHERE market_id = ?")
                .param(marketId).query(StallState.class).list();
    }

    public boolean zoneExists(long zoneId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM zones WHERE id = ?)")
                .param(zoneId).query(Boolean.class).single();
    }

    public List<MarketSummary> summaries(long zoneId) {
        return jdbc.sql("SELECT id FROM markets WHERE zone_id = ? ORDER BY id")
                .param(zoneId).query(Long.class).list().stream()
                .flatMap(id -> summary(id).stream())
                .toList();
    }

    public Optional<MarketSummary> summary(long marketId) {
        return market(marketId).map(found -> new MarketSummary(found.id(), found.name(), found.address(),
                jdbc.sql("SELECT id, name, number FROM stalls WHERE market_id = ? ORDER BY id")
                        .param(marketId).query(MarketSummary.Spot.class).list()));
    }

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

    private static Market toMarket(ResultSet row, int index) throws SQLException {
        return new Market(row.getLong("id"), row.getLong("zone_id"), row.getString("name"), row.getString("address"),
                row.getObject("latitude", Double.class), row.getObject("longitude", Double.class),
                List.of((String[]) row.getArray("photos").getArray()));
    }

    private static String[] array(List<String> photos) {
        return photos == null ? null : photos.toArray(String[]::new);
    }

    private static long offset(int page) {
        return (long) Math.max(0, page) * pageSize;
    }
}
