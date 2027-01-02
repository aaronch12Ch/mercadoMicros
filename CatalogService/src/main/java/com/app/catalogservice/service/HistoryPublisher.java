package com.app.catalogservice.service;

import com.app.catalogservice.repository.OutboxRepository;
import com.app.catalogservice.repository.PriceHistoryStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Lleva a MongoDB los cambios pendientes. Si Mongo está caído, esperan en PostgreSQL. */
@Component
public class HistoryPublisher {

    private static final Logger log = LoggerFactory.getLogger(HistoryPublisher.class);

    private final OutboxRepository outbox;
    private final PriceHistoryStore history;

    HistoryPublisher(OutboxRepository outbox, PriceHistoryStore history) {
        this.outbox = outbox;
        this.history = history;
    }

    /** Pasa a MongoDB los cambios pendientes. */
    @Scheduled(fixedDelayString = "${app.history-delay}", initialDelayString = "${app.history-delay}")
    public void publish() {
        try {
            for (var change : outbox.pending()) {
                history.save(change);
                outbox.published(change.eventId());
            }
        } catch (RuntimeException failure) {
            log.error("event=history_publish_failed error={}", failure.getClass().getName());
        }
    }
}
