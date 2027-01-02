package com.app.rewardservice.repository;

import com.app.rewardservice.dto.Requests;
import com.app.rewardservice.model.Balance;
import com.app.rewardservice.model.Program;
import com.app.rewardservice.model.Reward;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RewardRepository {

    private static final int pageSize = 50;

    private final JdbcClient jdbc;

    RewardRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param stallId local.
     * @return su programa, si tiene.
     */
    public Optional<Program> program(long stallId) {
        return jdbc.sql("SELECT * FROM reward_programs WHERE stall_id = ?")
                .param(stallId).query(Program.class).optional();
    }

    /**
     * @param stallId local.
     * @param program pesos por punto y si está activo.
     */
    public void saveProgram(long stallId, Requests.Program program) {
        jdbc.sql("""
                INSERT INTO reward_programs (stall_id, pesos_per_point, active) VALUES (?, ?, ?)
                ON CONFLICT (stall_id) DO UPDATE SET pesos_per_point = excluded.pesos_per_point,
                    active = excluded.active""")
                .params(stallId, program.pesosPerPoint(), program.active()).update();
    }

    /**
     * @param stallId local.
     * @return hasta 100 premios, del más barato al más caro.
     */
    public List<Reward> rewards(long stallId) {
        return jdbc.sql("SELECT * FROM rewards WHERE stall_id = ? ORDER BY points_cost, id LIMIT 100")
                .param(stallId).query(Reward.class).list();
    }

    /**
     * @param id premio.
     * @return el premio, si existe.
     */
    public Optional<Reward> reward(long id) {
        return jdbc.sql("SELECT * FROM rewards WHERE id = ?").param(id).query(Reward.class).optional();
    }

    /**
     * @param stallId local.
     * @param reward datos.
     * @return el id nuevo.
     */
    public long createReward(long stallId, Requests.Reward reward) {
        return jdbc.sql("""
                INSERT INTO rewards (stall_id, name, points_cost, discount) VALUES (?, ?, ?, ?) RETURNING id""")
                .params(stallId, reward.name().strip(), reward.pointsCost(), reward.discount())
                .query(Long.class).single();
    }

    /**
     * @param stallId local.
     * @param id premio.
     * @param reward datos.
     * @return true si era de ese local.
     */
    public boolean updateReward(long stallId, long id, Requests.Reward reward) {
        return jdbc.sql("""
                UPDATE rewards SET name = ?, points_cost = ?, discount = ?, active = ?
                WHERE id = ? AND stall_id = ?""")
                .params(reward.name().strip(), reward.pointsCost(), reward.discount(),
                        reward.active() == null || reward.active(), id, stallId)
                .update() == 1;
    }

    /**
     * @param clientId cliente.
     * @param page número de página.
     * @return sus saldos por local.
     */
    public List<Balance> balances(long clientId, int page) {
        return jdbc.sql("""
                SELECT stall_id, balance FROM reward_accounts WHERE client_id = ?
                ORDER BY stall_id LIMIT ? OFFSET ?""")
                .params(clientId, pageSize, (long) Math.max(0, page) * pageSize).query(Balance.class).list();
    }

    /**
     * Verdadero solo la primera vez.
     * @param eventId aviso.
     * @return true solo la primera vez que se ve.
     */
    public boolean firstTime(UUID eventId) {
        return jdbc.sql("INSERT INTO processed_events (event_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(eventId).update() == 1;
    }

    /**
     * Hasta terminar la transacción, nadie más toca los puntos de ese pedido.
     * @param orderId pedido.
     */
    public void lockOrder(long orderId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(?)").param(orderId).query((row, number) -> 0).single();
    }

    /**
     * @param orderId pedido.
     * @return true si ya se canceló.
     */
    public boolean cancelled(long orderId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM cancelled_orders WHERE order_id = ?)")
                .param(orderId).query(Boolean.class).single();
    }

    /** @param orderId pedido cancelado. */
    public void markCancelled(long orderId) {
        jdbc.sql("INSERT INTO cancelled_orders (order_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(orderId).update();
    }

    /**
     * Suma puntos una sola vez por pedido.
     * @param clientId cliente.
     * @param stallId local.
     * @param orderId pedido.
     * @param points puntos ganados.
     */
    public void earn(long clientId, long stallId, long orderId, int points) {
        long account = jdbc.sql("""
                INSERT INTO reward_accounts (client_id, stall_id) VALUES (?, ?)
                ON CONFLICT (client_id, stall_id) DO UPDATE SET stall_id = excluded.stall_id
                RETURNING id""")
                .params(clientId, stallId).query(Long.class).single();
        if (movement(account, orderId, "EARNED", points)) {
            addBalance(account, points);
        }
    }

    /**
     * Falso si no alcanza el saldo. La resta y la comprobación son una sola sentencia.
     * @param clientId cliente.
     * @param stallId local.
     * @param orderId pedido.
     * @param points puntos a gastar.
     * @return false si no alcanza el saldo.
     */
    public boolean spend(long clientId, long stallId, long orderId, int points) {
        var account = jdbc.sql("""
                UPDATE reward_accounts SET balance = balance - ?
                WHERE client_id = ? AND stall_id = ? AND balance >= ? RETURNING id""")
                .params(points, clientId, stallId, points).query(Long.class).optional();
        account.ifPresent(id -> movement(id, orderId, "REDEEMED", -points));
        return account.isPresent();
    }

    /**
     * Devuelve los puntos gastados en un pedido.
     * @param orderId pedido.
     */
    public void giveBack(long orderId) {
        var spent = jdbc.sql("""
                SELECT account_id, -points AS points FROM reward_movements
                WHERE order_id = ? AND kind = 'REDEEMED'""")
                .param(orderId)
                .query((row, number) -> new long[] {row.getLong("account_id"), row.getInt("points")}).list();
        for (var movement : spent) {
            if (movement(movement[0], orderId, "RETURNED", (int) movement[1])) {
                addBalance(movement[0], (int) movement[1]);
            }
        }
    }

    /**
     * Anota un movimiento de puntos.
     * @param account cuenta de puntos.
     * @param orderId pedido.
     * @param kind tipo.
     * @param points cuántos.
     * @return false si ya estaba anotado.
     */
    private boolean movement(long account, long orderId, String kind, int points) {
        return jdbc.sql("""
                INSERT INTO reward_movements (account_id, order_id, kind, points) VALUES (?, ?, ?, ?)
                ON CONFLICT DO NOTHING""")
                .params(account, orderId, kind, points).update() == 1;
    }

    /**
     * @param account cuenta de puntos.
     * @param points lo que se suma.
     */
    private void addBalance(long account, int points) {
        jdbc.sql("UPDATE reward_accounts SET balance = balance + ? WHERE id = ?").params(points, account).update();
    }
}
