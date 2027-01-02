package com.app.marketservice.event;

import com.app.marketservice.repository.StallRepository;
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

    private final StallRepository stallData;
    private final JsonMapper json;

    UserChangeListener(JsonMapper json, StallRepository stallData) {
        this.stallData = stallData;
        this.json = json;
    }

    /** @param message aviso de un cambio de usuario. */
    @RabbitListener(queues = "market.users")
    void receive(Message message) {
        apply(new String(message.getBody(), StandardCharsets.UTF_8));
    }

    /**
     * Libera el local de quien se eliminó o dejó de ser trabajador.
     * @param body el cambio en JSON.
     */
    public void apply(String body) {
        var event = json.readTree(body);
        var action = event.path("action").asString();
        boolean leftTheJob = action.equals("DELETED")
                || action.equals("ROLE_CHANGED") && !event.path("newValue").path("role").asString().equals("WORKER");
        if (leftTheJob) {
            long userId = event.path("entityId").asLong();
            stallData.stallOf(userId).ifPresent(stall -> {
                stallData.removeMember(stall, userId);
                log.info("event=member_released stallId={} userId={}", stall, userId);
            });
        }
    }
}
