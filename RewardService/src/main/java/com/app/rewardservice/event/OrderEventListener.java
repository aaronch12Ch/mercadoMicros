package com.app.rewardservice.event;

import com.app.rewardservice.config.MessagingConfig;
import com.app.rewardservice.service.PointsService;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OrderEventListener {

    private final PointsService points;
    private final JsonMapper json;

    OrderEventListener(PointsService points, JsonMapper json) {
        this.points = points;
        this.json = json;
    }

    /** @param message aviso de un pedido. */
    @RabbitListener(queues = MessagingConfig.queue)
    void receive(Message message) {
        var body = new String(message.getBody(), StandardCharsets.UTF_8);
        points.apply(json.readValue(body, OrderEvent.class));
    }
}
