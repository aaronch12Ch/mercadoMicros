package com.app.authservice.service;

import com.app.authservice.config.AppProperties;
import com.app.authservice.model.LinkPurpose;
import com.app.authservice.repository.AccountRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Enlaces de un solo uso: en la base solo queda su huella. */
@Component
public class Links {

    private final AccountRepository accounts;
    private final Notifier notifier;
    private final AppProperties properties;
    private final Clock clock;

    Links(AccountRepository accounts, Notifier notifier, AppProperties properties, Clock clock) {
        this.accounts = accounts;
        this.notifier = notifier;
        this.properties = properties;
        this.clock = clock;
    }

    void send(long userId, String email, String name, LinkPurpose purpose) {
        var lifetime = purpose == LinkPurpose.RECOVERY ? Duration.ofMinutes(30) : Duration.ofHours(48);
        var kind = switch (purpose) {
            case CONFIRMATION -> Notifier.Kind.CONFIRMATION;
            case INVITATION -> Notifier.Kind.INVITATION;
            case RECOVERY -> Notifier.Kind.RECOVERY;
        };
        var token = Passwords.randomToken();
        accounts.saveLink(userId, purpose, Passwords.fingerprint(token), clock.instant().plus(lifetime));
        notifier.send(kind, email, name, properties.webUrl() + "/activar#" + token);
    }
}
