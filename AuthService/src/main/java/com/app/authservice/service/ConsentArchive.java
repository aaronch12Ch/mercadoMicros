package com.app.authservice.service;

import com.app.authservice.repository.ConsentRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Guarda un archivo por cada aceptación, con el texto aceptado. Va aparte del registro para que una falla de S3 no
 * impida crear cuentas: lo que no se pudo guardar se reintenta.
 */
@Service
public class ConsentArchive {

    private static final Logger log = LoggerFactory.getLogger(ConsentArchive.class);

    private final ConsentRepository consents;
    private final ConsentStorage storage;
    private final Clock clock;

    ConsentArchive(ConsentRepository consents, ConsentStorage storage, Clock clock) {
        this.consents = consents;
        this.storage = storage;
        this.clock = clock;
    }

    /** Cada minuto guarda en S3 las aceptaciones pendientes. */
    @Scheduled(fixedDelayString = "${app.consent-delay:PT1M}", initialDelayString = "${app.consent-delay:PT1M}")
    public void archivePending() {
        if (!storage.enabled()) {
            return;
        }
        for (var consent : consents.pending()) {
            // El nombre del archivo no lleva datos personales.
            var key = "consents/%s/%s-%d.txt".formatted(consent.version(),
                    consent.acceptedAt().atZone(ZoneOffset.UTC).toLocalDate(), consent.id());
            var content = """
                    PRUEBA DE ACEPTACIÓN
                    Folio: %d
                    Usuario: %d
                    Correo: %s
                    Versión aceptada: %s
                    Fecha y hora (UTC): %s
                    Dirección IP: %s

                    TEXTO ACEPTADO

                    %s""".formatted(consent.id(), consent.userId(), consent.email(), consent.version(),
                    consent.acceptedAt(), consent.ip(), text(consent.version()));
            try {
                storage.put(key, content);
            } catch (RuntimeException failure) {
                log.error("event=consent_archive_failed id={} error={}", consent.id(), failure.getClass().getName());
                return;
            }
            consents.markArchived(consent.id(), clock.instant());
        }
    }

    /**
     * @param version versión de los textos.
     * @return el texto del aviso y los términos de esa versión.
     */
    private static String text(String version) {
        try (var input = new ClassPathResource("legal/Version" + version.replace("-", "") + ".txt").getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException missing) {
            throw new UncheckedIOException(missing);
        }
    }
}
