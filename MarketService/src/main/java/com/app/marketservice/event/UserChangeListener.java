package com.app.marketservice.event;

import com.app.marketservice.repository.MarketRepository;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Quien se elimina o deja de ser trabajador ya no atiende ningún local. */
@Component
public class UserChangeListener {

    private static final Logger log = LoggerFactory.getLogger(UserChangeListener.class);

    private final MarketRepository markets;
    private final JsonMapper json;

    UserChangeListener(MarketRepository markets, JsonMapper json) {
        this.markets = markets;
        this.json = json;
    }

    @RabbitListener(queues = "market.users")
    void receive(Message message) {
        apply(new String(message.getBody(), StandardCharsets.UTF_8));
    }

    public void apply(String body) {
        var event = json.readTree(body);
        var action = event.path("action").asString();
        boolean leftTheJob = action.equals("DELETED")
                || action.equals("ROLE_CHANGED") && !event.path("newValue").path("role").asString().equals("WORKER");
        if (leftTheJob) {
            long userId = event.path("entityId").asLong();
            markets.stallOf(userId).ifPresent(stall -> {
                markets.removeMember(stall, userId);
                log.info("event=member_released stallId={} userId={}", stall, userId);
            });
        }
    }
}
