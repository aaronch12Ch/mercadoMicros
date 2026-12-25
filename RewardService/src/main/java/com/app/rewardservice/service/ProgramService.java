package com.app.rewardservice.service;

import com.app.rewardservice.dto.Requests;
import com.app.rewardservice.dto.Responses;
import com.app.rewardservice.exception.ApiException;
import com.app.rewardservice.repository.RewardRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Las reglas y premios de cada local. */
@Service
public class ProgramService {

    private final RewardRepository rewards;
    private final StallDirectory stalls;

    ProgramService(RewardRepository rewards, StallDirectory stalls) {
        this.rewards = rewards;
        this.stalls = stalls;
    }

    public record Actor(long userId, boolean administrator) {
    }

    public Responses.Program get(long stallId) {
        var program = rewards.program(stallId).orElseThrow(ProgramService::missing);
        return new Responses.Program(stallId, program.pesosPerPoint(), program.active(), rewards.rewards(stallId));
    }

    public Responses.Program save(Actor actor, long stallId, Requests.Program request) {
        authorize(actor, stallId);
        if (actor.administrator() && !stalls.exists(stallId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "El local no existe.");
        }
        rewards.saveProgram(stallId, request);
        return get(stallId);
    }

    public Responses.Program add(Actor actor, long stallId, Requests.Reward request) {
        authorize(actor, stallId);
        if (rewards.program(stallId).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "Primero define cuántos pesos dan un punto.");
        }
        rewards.createReward(stallId, request);
        return get(stallId);
    }

    public Responses.Program change(Actor actor, long stallId, long rewardId, Requests.Reward request) {
        authorize(actor, stallId);
        if (!rewards.updateReward(stallId, rewardId, request)) {
            throw missing();
        }
        return get(stallId);
    }

    private void authorize(Actor actor, long stallId) {
        if (!actor.administrator() && stalls.stallOf(actor.userId()).filter(own -> own == stallId).isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ese local no es el tuyo.");
        }
    }

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "No existe.");
    }
}
