package com.app.auditservice.service;

import com.app.auditservice.event.ChangeEvent;
import com.app.auditservice.model.Entry;
import com.app.auditservice.repository.AuditRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuditService {

    private final AuditRepository entries;
    private final Authors authors;
    private final TransactionTemplate transaction;

    AuditService(AuditRepository entries, Authors authors, TransactionTemplate transaction) {
        this.entries = entries;
        this.authors = authors;
        this.transaction = transaction;
    }

    /** Puede llegar repetido: se escribe una sola vez. */
    public void add(ChangeEvent event) {
        if (entries.processed(event.eventId())) {
            return;
        }
        // La consulta a AuthService queda fuera de la transacción.
        var author = authors.find(event.authorId());
        transaction.executeWithoutResult(status -> {
            if (entries.firstTime(event.eventId())) {
                entries.add(event, author);
            }
        });
    }

    public List<Entry> find(String entity, String action, Instant from, Instant to, int page) {
        return entries.find(entity, action, from, to, page);
    }
}
