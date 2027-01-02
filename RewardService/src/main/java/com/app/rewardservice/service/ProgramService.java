package com.app.rewardservice.service;

import com.app.rewardservice.event.AuditOutbox;
import org.springframework.transaction.annotation.Transactional;
import com.app.rewardservice.dto.Requests;
import com.app.rewardservice.dto.Responses;
import com.app.rewardservice.exception.ApiException;
import com.app.rewardservice.repository.RewardRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Las reglas y premios de cada local. */
@Service
public class ProgramService {

    private final AuditOutbox audit;
    private final RewardRepository rewards;
    private final StallDirectory stalls;

    ProgramService(RewardRepository rewards, StallDirectory stalls,
            AuditOutbox audit) {
        this.audit = audit;
        this.rewards = rewards;
        this.stalls = stalls;
    }

    public record Actor(long userId, boolean administrator) {
    }

    /**
     * @param stallId local.
     * @return programa y premios; 404 si no tiene.
     */
    public Responses.Program get(long stallId) {
        var program = rewards.program(stallId).orElseThrow(ProgramService::missing);
        return new Responses.Program(stallId, program.pesosPerPoint(), program.active(), rewards.rewards(stallId));
    }

    /**
     * @param actor quién lo hace.
     * @param stallId local.
     * @param request reglas.
     * @return el programa.
     */
    @Transactional
    public Responses.Program save(Actor actor, long stallId, Requests.Program request) {
        authorize(actor, stallId);
        if (actor.administrator() && !stalls.exists(stallId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "El local no existe.");
        }
        var before = audit.snapshot("reward_programs", "stall_id", stallId);
        rewards.saveProgram(stallId, request);
        audit.record("REWARD_PROGRAM", "SAVED", stallId, stallId, before,
                audit.snapshot("reward_programs", "stall_id", stallId));
        return get(stallId);
    }

    /**
     * @param actor quién lo hace.
     * @param stallId local.
     * @param request premio.
     * @return el programa con el premio.
     */
    @Transactional
    public Responses.Program add(Actor actor, long stallId, Requests.Reward request) {
        authorize(actor, stallId);
        if (rewards.program(stallId).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "Primero define cuántos pesos dan un punto.");
        }
        long rewardId = rewards.createReward(stallId, request);
        audit.record("REWARD", "CREATED", rewardId, stallId, null, audit.snapshot("rewards", rewardId));
        return get(stallId);
    }

    /**
     * @param actor quién lo hace.
     * @param stallId local.
     * @param rewardId premio.
     * @param request datos.
     * @return el programa.
     */
    @Transactional
    public Responses.Program change(Actor actor, long stallId, long rewardId, Requests.Reward request) {
        authorize(actor, stallId);
        var before = audit.snapshot("rewards", rewardId);
        if (!rewards.updateReward(stallId, rewardId, request)) {
            throw missing();
        }
        audit.record("REWARD", "UPDATED", rewardId, stallId, before, audit.snapshot("rewards", rewardId));
        return get(stallId);
    }

    /**
     * @param actor quién.
     * @param stallId local; error 403 si no es suyo.
     */
    private void authorize(Actor actor, long stallId) {
        if (!actor.administrator() && stalls.stallOf(actor.userId()).filter(own -> own == stallId).isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ese local no es el tuyo.");
        }
    }

    /** @return error 404. */
    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "No existe.");
    }
}
