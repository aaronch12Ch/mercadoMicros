package com.app.orderservice.event;

import com.app.orderservice.repository.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Si RabbitMQ está caído, los avisos esperan en PostgreSQL. */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository outbox;
    private final EventBus bus;

    OutboxPublisher(OutboxRepository outbox, EventBus bus) {
        this.outbox = outbox;
        this.bus = bus;
    }

    /** Envía los avisos pendientes; si falla, se reintenta después. */
    @Scheduled(fixedDelayString = "${app.event-delay}", initialDelayString = "${app.event-delay}")
    public void publish() {
        try {
            for (var event : outbox.pending()) {
                bus.publish(event.type(), event.payload());
                outbox.published(event.eventId());
            }
        } catch (RuntimeException failure) {
            log.error("event=outbox_publish_failed error={}", failure.getClass().getName());
        }
    }
}
