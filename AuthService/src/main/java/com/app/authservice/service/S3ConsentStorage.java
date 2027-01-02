package com.app.authservice.service;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** Las claves salen de las variables AWS_*, nunca del código. La carpeta consents/ no debe ser pública. */
@Component
public class S3ConsentStorage implements ConsentStorage {

    private final String bucket;
    private final String region;
    private final String endpoint;
    private S3Client client;

    S3ConsentStorage(@Value("${app.bucket:}") String bucket, @Value("${app.region:}") String region,
            @Value("${app.s3-endpoint:}") String endpoint) {
        this.bucket = bucket;
        this.region = region;
        this.endpoint = endpoint;
    }

    /** @return true si hay bucket y región configurados. */
    @Override
    public boolean enabled() {
        return !bucket.isBlank() && !region.isBlank();
    }

    /**
     * Guarda un archivo de texto en S3.
     * @param key nombre.
     * @param content texto.
     */
    @Override
    public synchronized void put(String key, String content) {
        if (client == null) {
            var builder = S3Client.builder().region(Region.of(region));
            // Solo en desarrollo: S3 simulado.
            if (!endpoint.isBlank()) {
                builder.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
            }
            client = builder.build();
        }
        client.putObject(request -> request.bucket(bucket).key(key).contentType("text/plain; charset=utf-8"),
                RequestBody.fromString(content));
    }
}
