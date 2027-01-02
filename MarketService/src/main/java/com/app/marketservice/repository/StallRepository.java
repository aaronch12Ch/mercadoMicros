package com.app.marketservice.repository;

import com.app.marketservice.dto.Requests;
import com.app.marketservice.model.Stall;
import com.app.marketservice.model.StallState;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Los locales y quién los atiende. */
@Repository
public class StallRepository {

    private final JdbcClient jdbc;

    StallRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param marketId mercado, o null.
     * @param page número de página.
     * @param includeHidden si incluye los no autorizados.
     * @return los locales.
     */
    public List<Stall> stalls(Long marketId, int page, boolean includeHidden) {
        return jdbc.sql("""
                SELECT * FROM stalls
                WHERE (CAST(:market AS BIGINT) IS NULL OR market_id = :market) AND (:all OR authorized)
                ORDER BY id LIMIT :size OFFSET :offset""")
                .param("all", includeHidden).param("market", marketId).param("size", MarketRepository.pageSize).param("offset", MarketRepository.offset(page))
                .query(Stall.class).list();
    }

    /**
     * @param id local.
     * @return el local, si existe.
     */
    public Optional<Stall> stall(long id) {
        return jdbc.sql("SELECT * FROM stalls WHERE id = ?").param(id).query(Stall.class).optional();
    }

    /**
     * @param stall datos.
     * @return el id nuevo.
     */
    public long createStall(Requests.Stall stall) {
        return jdbc.sql("""
                INSERT INTO stalls (market_id, name, number, image_url, image_url2)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(stall.marketId(), stall.name().strip(), stall.number().strip(), stall.imageUrl(),
                        stall.imageUrl2())
                .query(Long.class).single();
    }

    /**
     * Falso si alguien más guardó después de que se leyó esa versión.
     * @param id local.
     * @param stall datos y versión leída.
     * @return false si alguien guardó antes.
     */
    public boolean updateStall(long id, Requests.Stall stall) {
        return jdbc.sql("""
                UPDATE stalls SET market_id = ?, name = ?, number = ?, image_url = ?, image_url2 = ?,
                    version = version + 1
                WHERE id = ? AND version = ?""")
                .params(stall.marketId(), stall.name().strip(), stall.number().strip(), stall.imageUrl(),
                        stall.imageUrl2(), id, stall.version())
                .update() == 1;
    }

    /**
     * Abrir o cerrar no cambia la versión: no debe estorbar a quien edita los datos.
     * @param id local.
     * @param open abierto o cerrado.
     */
    public void setOpen(long id, boolean open) {
        jdbc.sql("UPDATE stalls SET open = ? WHERE id = ?").params(open, id).update();
    }

    /** @param id local que ya entregó su carta. */
    public void authorize(long id) {
        jdbc.sql("UPDATE stalls SET authorized = TRUE WHERE id = ?").param(id).update();
    }

    /**
     * @param id local.
     * @return true si se borró.
     */
    public boolean deleteStall(long id) {
        return jdbc.sql("DELETE FROM stalls WHERE id = ?").param(id).update() == 1;
    }

    /**
     * @param stallId local.
     * @return ids de sus trabajadores.
     */
    public List<Long> members(long stallId) {
        return jdbc.sql("SELECT user_id FROM stall_members WHERE stall_id = ? ORDER BY user_id")
                .param(stallId).query(Long.class).list();
    }

    /**
     * @param stallId local.
     * @param userId trabajador.
     */
    public void addMember(long stallId, long userId) {
        jdbc.sql("INSERT INTO stall_members (stall_id, user_id) VALUES (?, ?)").params(stallId, userId).update();
    }

    /**
     * @param stallId local.
     * @param userId trabajador.
     * @return true si lo atendía.
     */
    public boolean removeMember(long stallId, long userId) {
        return jdbc.sql("DELETE FROM stall_members WHERE stall_id = ? AND user_id = ?")
                .params(stallId, userId).update() == 1;
    }

    /**
     * @param userId trabajador.
     * @return su local, si tiene.
     */
    public Optional<Long> stallOf(long userId) {
        return jdbc.sql("SELECT stall_id FROM stall_members WHERE user_id = ?")
                .param(userId).query(Long.class).optional();
    }

    /**
     * @param marketId mercado.
     * @return ids de sus locales.
     */
    public List<Long> stallIds(long marketId) {
        return jdbc.sql("SELECT id FROM stalls WHERE market_id = ? ORDER BY id")
                .param(marketId).query(Long.class).list();
    }

    /**
     * @param marketId mercado.
     * @return cada local y si recibe pedidos.
     */
    public List<StallState> stallStates(long marketId) {
        return jdbc.sql("SELECT id, open AND authorized AS open FROM stalls WHERE market_id = ?")
                .param(marketId).query(StallState.class).list();
    }
}
