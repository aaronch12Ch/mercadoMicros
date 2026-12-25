package com.app.mediaservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.mediaservice.config.AppProperties;
import com.app.mediaservice.service.S3ObjectStorage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

// Contra un S3 simulado. Sin Docker se salta en la PC; en CI siempre se ejecuta.
@Testcontainers(disabledWithoutDocker = true)
class S3ObjectStorageTest {

    @Container
    static GenericContainer<?> s3 = new GenericContainer<>("adobe/s3mock:latest")
            .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", "test")
            .withExposedPorts(9090);

    @Test
    void uploadsAndDeletes() {
        var client = S3Client.builder()
                .region(Region.US_EAST_1)
                .endpointOverride(URI.create("http://" + s3.getHost() + ":" + s3.getMappedPort(9090)))
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
        var properties = new AppProperties("a", "a", "a", "a", "a", "a", "a", "test", "us-east-1", null);
        var storage = new S3ObjectStorage(client, properties);

        storage.put("images/a.png", "image/png", new ByteArrayInputStream(new byte[] {1, 2, 3}), 3);
        assertThat(client.headObject(request -> request.bucket("test").key("images/a.png")).contentType())
                .isEqualTo("image/png");
        storage.delete("images/a.png");
        assertThat(client.listObjectsV2(request -> request.bucket("test")).contents()).isEmpty();
    }
}
