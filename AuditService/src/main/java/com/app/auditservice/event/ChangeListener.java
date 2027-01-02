package com.app.auditservice.event;

import com.app.auditservice.service.AuditService;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ChangeListener {

    private final AuditService audit;
    private final JsonMapper json;

    ChangeListener(AuditService audit, JsonMapper json) {
        this.audit = audit;
        this.json = json;
    }

    /** @param message cambio que llega por RabbitMQ. */
    @RabbitListener(queues = "audit.entries")
    void receive(Message message) {
        apply(new String(message.getBody(), StandardCharsets.UTF_8));
    }

    /** @param body el cambio en JSON. */
    public void apply(String body) {
        audit.add(json.readValue(body, ChangeEvent.class));
    }
}
