package com.app.mediaservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.mediaservice.security.SessionRegistry;
import com.app.mediaservice.service.CleanupService;
import com.app.mediaservice.service.ObjectStorage;
import com.app.mediaservice.service.UsageClient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "CATALOG_URL=http://localhost:1", "MARKET_URL=http://localhost:1", "S3_BUCKET=test", "AWS_REGION=us-east-1",
        "MEDIA_BASE_URL=http://cdn.test"})
@Import(MediaFlowTest.Fakes.class)
class MediaFlowTest {

    private static final int fiveMegabytes = 5 * 1024 * 1024;
    private static final byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    static final Map<String, byte[]> stored = new HashMap<>();
    static final Set<String> used = new HashSet<>();
    static boolean ownersDown;
    static Instant now = Instant.now();

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        SessionRegistry testSessions() {
            return token -> true;
        }

        @Bean
        @Primary
        ObjectStorage testStorage() {
            return new ObjectStorage() {
                @Override
                public void put(String key, String contentType, InputStream content, long size) {
                    try {
                        stored.put(key, content.readAllBytes());
                    } catch (IOException failure) {
                        throw new UncheckedIOException(failure);
                    }
                }

                @Override
                public byte[] get(String key) {
                    return stored.get(key);
                }

                @Override
                public void delete(String key) {
                    stored.remove(key);
                }
            };
        }

        @Bean
        @Primary
        UsageClient testUsage() {
            return keys -> {
                if (ownersDown) {
                    throw new IllegalStateException("Sin respuesta");
                }
                return used;
            };
        }

        @Bean
        @Primary
        Clock testClock() {
            return new Clock() {
                @Override
                public Instant instant() {
                    return now;
                }

                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }
            };
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.properties(registry);
    }

    @Autowired
    private CleanupService cleanup;
    @Autowired
    private JdbcClient jdbc;
    @Value("${local.server.port}")
    private int port;

    @BeforeEach
    void clean() {
        stored.clear();
        used.clear();
        ownersDown = false;
        jdbc.sql("DELETE FROM media_files").update();
        jdbc.sql("DELETE FROM letters").update();
    }

    @Test
    void onlyTheAdministratorUploadsAndReadsStallLetters() throws Exception {
        var pdf = "%PDF-1.7 carta".getBytes(StandardCharsets.UTF_8);
        assertThat(letter(pdf, "WORKER").statusCode()).isEqualTo(403);
        assertThat(letter("hola".getBytes(StandardCharsets.UTF_8), "ADMIN").statusCode()).isEqualTo(400);
        assertThat(letter(pdf, "ADMIN").statusCode()).isEqualTo(204);
        assertThat(stored.keySet()).singleElement().asString().startsWith("documents/letters/STALL/7/");

        var id = jdbc.sql("SELECT id FROM letters").query(Long.class).single();
        assertThat(read("/api/v1/media/letters", "ADMIN").body()).contains("\"ownerType\":\"STALL\"", "\"ownerId\":7", "Ana Ruiz");
        assertThat(read("/api/v1/media/letters", "WORKER").statusCode()).isEqualTo(403);
        assertThat(read("/api/v1/media/letters/" + id + "/file", "ADMIN").body()).isEqualTo("%PDF-1.7 carta");
        assertThat(read("/api/v1/media/letters/" + id + "/file", null).statusCode()).isEqualTo(401);
    }

    private HttpResponse<String> read(String path, String role) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (role != null) {
            request.header("Authorization", "Bearer " + TestSupport.token(1, role));
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> letter(byte[] content, String role) throws Exception {
        var body = new ByteArrayOutputStream();
        for (var field : new String[][] {{"ownerType", "STALL"}, {"ownerId", "7"}, {"signer", "Ana Ruiz"}, {"signedOn", "2026-01-15"}}) {
            body.write(("--edge\r\nContent-Disposition: form-data; name=\"" + field[0] + "\"\r\n\r\n" + field[1]
                    + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        body.write(("--edge\r\nContent-Disposition: form-data; name=\"file\"; filename=\"c.pdf\""
                + "\r\nContent-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(content);
        body.write("\r\n--edge--\r\n".getBytes(StandardCharsets.UTF_8));
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/media/letters"))
                .header("Content-Type", "multipart/form-data; boundary=edge")
                .header("Authorization", "Bearer " + TestSupport.token(1, role))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void storesTheImageUnderItsOwnName() throws Exception {
        var response = upload(png, "secreto de Ana.jpg", "WORKER");
        assertThat(response.statusCode()).isEqualTo(201);
        // La extensión sale del contenido, no del nombre.
        assertThat(response.body()).contains("http://cdn.test/images/").contains(".png").doesNotContain("Ana");
        assertThat(stored).hasSize(1);
    }

    @Test
    void rejectsWhatIsNotAnImage() throws Exception {
        var svg = "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8);
        for (var content : List.of(svg, "MZ programa".getBytes(StandardCharsets.UTF_8), new byte[0])) {
            assertThat(upload(content, "foto.png", "ADMIN").statusCode()).isEqualTo(400);
        }
        assertThat(stored).isEmpty();
    }

    @Test
    void acceptsExactlyFiveMegabytesAndNotOneMore() throws Exception {
        assertThat(upload(Arrays.copyOf(png, fiveMegabytes), "a.png", "ADMIN").statusCode()).isEqualTo(201);
        assertThat(upload(Arrays.copyOf(png, fiveMegabytes + 1), "b.png", "ADMIN").statusCode()).isEqualTo(413);
    }

    @Test
    void clientsAndCouriersCannotUpload() throws Exception {
        assertThat(upload(png, "a.png", "CLIENT").statusCode()).isEqualTo(403);
        assertThat(upload(png, "a.png", "COURIER").statusCode()).isEqualTo(403);
        assertThat(upload(png, "a.png", null).statusCode()).isEqualTo(401);
    }

    @Test
    void deletesOnlyAfterADayUnused() throws Exception {
        upload(png, "a.png", "ADMIN");
        upload(png, "b.png", "ADMIN");
        var kept = stored.keySet().iterator().next();
        used.add(kept);

        cleanup.clean();
        assertThat(stored).hasSize(2);

        now = now.plus(Duration.ofHours(25));
        ownersDown = true;
        cleanup.clean();
        assertThat(stored).hasSize(2);

        ownersDown = false;
        cleanup.clean();
        assertThat(stored).containsOnlyKeys(kept);

        // Cuando deja de usarse, vuelve a tener un día de margen.
        used.clear();
        cleanup.clean();
        assertThat(stored).containsOnlyKeys(kept);
        now = now.plus(Duration.ofHours(25));
        cleanup.clean();
        assertThat(stored).isEmpty();
    }

    private HttpResponse<String> upload(byte[] content, String name, String role) throws Exception {
        var body = new ByteArrayOutputStream();
        body.write(("--edge\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name
                + "\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(content);
        body.write("\r\n--edge--\r\n".getBytes(StandardCharsets.UTF_8));
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/media/images"))
                .header("Content-Type", "multipart/form-data; boundary=edge")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (role != null) {
            request.header("Authorization", "Bearer " + TestSupport.token(1, role));
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
