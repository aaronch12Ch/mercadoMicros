package com.app.mediaservice.service;

import com.app.mediaservice.repository.MediaRepository;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Borra las imágenes que llevan 24 horas sin que nada las use. */
@Component
public class CleanupService {

    private static final Logger log = LoggerFactory.getLogger(CleanupService.class);
    private static final Duration grace = Duration.ofHours(24);
    private static final int batch = 100;

    private final MediaRepository files;
    private final UsageClient usage;
    private final ObjectStorage storage;
    private final Clock clock;

    CleanupService(MediaRepository files, UsageClient usage, ObjectStorage storage, Clock clock) {
        this.files = files;
        this.usage = usage;
        this.storage = storage;
        this.clock = clock;
    }

    /** Revisa todas las imágenes y borra las abandonadas. */
    @Scheduled(fixedDelayString = "${app.cleanup-delay}", initialDelayString = "${app.cleanup-delay}")
    public void clean() {
        try {
            var last = "";
            for (var keys = files.keysAfter(last, batch); !keys.isEmpty(); keys = files.keysAfter(last, batch)) {
                var used = usage.used(keys);
                for (var key : keys) {
                    if (used.contains(key)) {
                        files.used(key);
                    } else if (files.unusedBefore(key, clock.instant().minus(grace))) {
                        // Primero S3: si falla, el registro queda y se reintenta.
                        storage.delete(key);
                        files.remove(key);
                        log.info("event=image_deleted key={}", key);
                    } else {
                        files.unused(key, clock.instant());
                    }
                }
                last = keys.getLast();
            }
        } catch (RuntimeException failure) {
            log.error("event=cleanup_failed error={}", failure.getClass().getName());
        }
    }
}
