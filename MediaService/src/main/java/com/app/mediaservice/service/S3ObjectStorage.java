package com.app.mediaservice.service;

import com.app.mediaservice.config.AppProperties;
import java.io.InputStream;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

@Component
public class S3ObjectStorage implements ObjectStorage {

    private final S3Client client;
    private final String bucket;

    /**
     * @param client cliente de S3.
     * @param properties configuración con el bucket.
     */
    public S3ObjectStorage(S3Client client, AppProperties properties) {
        this.client = client;
        this.bucket = properties.bucket();
    }

    /**
     * @param key ruta.
     * @param contentType tipo.
     * @param content datos.
     * @param size tamaño.
     */
    @Override
    public void put(String key, String contentType, InputStream content, long size) {
        client.putObject(request -> request.bucket(bucket).key(key).contentType(contentType),
                RequestBody.fromInputStream(content, size));
    }

    /**
     * @param key ruta.
     * @return el contenido.
     */
    @Override
    public byte[] get(String key) {
        return client.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray();
    }

    /** @param key archivo que se borra. */
    @Override
    public void delete(String key) {
        client.deleteObject(request -> request.bucket(bucket).key(key));
    }
}
