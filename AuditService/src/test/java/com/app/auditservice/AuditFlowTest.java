package com.app.auditservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.auditservice.event.ChangeListener;
import com.app.auditservice.model.Author;
import com.app.auditservice.security.SessionRegistry;
import com.app.auditservice.service.Authors;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties =
        "spring.rabbitmq.listener.simple.auto-startup=false")
@Import(AuditFlowTest.Fakes.class)
class AuditFlowTest {

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        SessionRegistry testSessions() {
            return token -> true;
        }

        @Bean
        @Primary
        Authors testAuthors() {
            return userId -> new Author("Ana Admin", "ana@example.test");
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.properties(registry);
    }

    @Autowired
    private ChangeListener listener;
    @Autowired
    private JdbcClient jdbc;
    @Value("${local.server.port}")
    private int port;

    @Test
    void writesEachChangeOnceAndLetsOnlyTheAdministratorReadIt() throws Exception {
        var change = """
                {"eventId":"%s","entity":"ZONE","action":"UPDATED","entityId":4,"stallId":null,"authorId":1,
                 "authorRole":"ADMIN","oldValue":{"delivery_fee":20},"newValue":{"delivery_fee":25},
                 "occurredAt":"2026-03-05T10:15:30.5+00:00"}""".formatted(UUID.randomUUID());
        listener.apply(change);
        listener.apply(change);

        var path = "/api/v1/audit?entity=ZONE&from=2026-03-01T00:00:00Z";
        assertThat(get(path, TestSupport.token(1, "ADMIN")).body())
                .containsOnlyOnce("\"entityId\":4")
                .contains("Ana Admin", "\"delivery_fee\":25", "\"delivery_fee\":20");
        assertThat(get("/api/v1/audit?entity=STALL", TestSupport.token(1, "ADMIN")).body()).isEqualTo("[]");
        for (var role : new String[] {"WORKER", "COURIER", "CLIENT"}) {
            assertThat(get(path, TestSupport.token(2, role)).statusCode()).isEqualTo(403);
        }
        assertThat(get(path, null).statusCode()).isEqualTo(401);
    }

    @Test
    void theHistoryCannotBeChanged() {
        listener.apply("""
                {"eventId":"%s","entity":"USER","action":"DELETED","entityId":9,"authorId":1,"authorRole":"ADMIN",
                 "occurredAt":"2026-03-05T10:15:30Z"}""".formatted(UUID.randomUUID()));
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM audit_entries").update()).hasMessageContaining("historial");
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var http = HttpClient.newHttpClient()) {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
