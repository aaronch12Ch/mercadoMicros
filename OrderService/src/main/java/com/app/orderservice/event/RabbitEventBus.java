package com.app.orderservice.event;

import com.app.orderservice.config.MessagingConfig;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class RabbitEventBus implements EventBus {

    private final RabbitTemplate rabbit;

    RabbitEventBus(RabbitTemplate rabbit) {
        this.rabbit = rabbit;
    }

    /**
     * Publica el aviso en RabbitMQ y espera su confirmación.
     * @param type tipo de aviso.
     * @param payload contenido en JSON.
     */
    @Override
    public void publish(String type, String payload) {
        var message = MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .build();
        rabbit.invoke(channel -> {
            channel.send(MessagingConfig.exchange, "order." + type.toLowerCase(Locale.ROOT), message);
            channel.waitForConfirmsOrDie(5_000);
            return null;
        });
    }
}
