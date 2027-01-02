package com.app.mediaservice.service;

import com.app.mediaservice.config.AppProperties;
import com.app.mediaservice.exception.ApiException;
import com.app.mediaservice.model.ImageFormat;
import com.app.mediaservice.repository.MediaRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class ImageService {

    private static final Logger log = LoggerFactory.getLogger(ImageService.class);

    private final ObjectStorage storage;
    private final MediaRepository files;
    private final AppProperties properties;
    private final Clock clock;

    ImageService(ObjectStorage storage, MediaRepository files, AppProperties properties, Clock clock) {
        this.storage = storage;
        this.files = files;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Devuelve la dirección pública. El nombre original se descarta.
     * @param file imagen.
     * @param userId quién la sube.
     * @return su dirección pública.
     */
    public String upload(MultipartFile file, long userId) {
        try {
            ImageFormat format;
            try (var start = file.getInputStream()) {
                format = ImageFormat.of(start.readNBytes(16)).orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST, "Solo se aceptan imágenes JPG, PNG, WebP o AVIF."));
            }
            var key = "images/" + UUID.randomUUID() + "." + format.extension();
            // Se registra antes de subir: si algo falla, la limpieza no deja archivos huérfanos.
            files.add(key, format.contentType(), userId, clock.instant());
            try (var content = file.getInputStream()) {
                storage.put(key, format.contentType(), content, file.getSize());
            } catch (SdkException failure) {
                log.error("event=upload_failed error={}", failure.getClass().getName());
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "No pudimos subir la imagen.");
            }
            return properties.mediaBaseUrl() + "/" + key;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
