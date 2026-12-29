package com.app.notificationservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.notificationservice.service.MailSender;
import com.app.notificationservice.service.RejectedRecipientException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "SERVICE_CLIENT_SECRET=test-secret", "MAIL_MODE=smtp", "MAIL_FROM=app@example.test"})
@Import(NotificationServiceApplicationTest.FakeMail.class)
class NotificationServiceApplicationTest {

    static final List<String> sent = new ArrayList<>();

    @TestConfiguration
    static class FakeMail {

        @Bean
        @Primary
        MailSender fakeSender() {
            return (to, subject, html) -> {
                if (to.startsWith("rejected")) {
                    throw new RejectedRecipientException(new IllegalArgumentException());
                }
                if (to.startsWith("down")) {
                    throw new IllegalStateException();
                }
                sent.add(html);
            };
        }
    }

    @Value("${local.server.port}")
    private int port;

    @BeforeEach
    void clear() {
        sent.clear();
    }

    @Test
    void healthIsPublic() throws Exception {
        var request = HttpRequest.newBuilder(uri("/actuator/health")).build();
        assertThat(status(request)).isEqualTo(200);
    }

    @Test
    void mailNeedsTheServiceSecret() throws Exception {
        assertThat(status(mail("wrong", "Ana"))).isEqualTo(401);
        assertThat(sent).isEmpty();
    }

    @Test
    void tellsARejectedAddressApartFromAMailOutage() throws Exception {
        assertThat(status(mail("test-secret", "Ana", "rejected@example.test"))).isEqualTo(422);
        assertThat(status(mail("test-secret", "Ana", "down@example.test"))).isEqualTo(503);
    }

    @Test
    void escapesWhatPeopleType() throws Exception {
        assertThat(status(mail("test-secret", "<b>Ana</b>"))).isEqualTo(204);
        assertThat(sent).singleElement().asString().contains("&lt;b&gt;Ana").doesNotContain("<b>Ana");
    }

    private HttpRequest mail(String secret, String name) {
        return mail(secret, name, "ana@example.test");
    }

    private HttpRequest mail(String secret, String name, String to) {
        var body = """
                {"kind":"ACCESS_CODE","to":"%s","name":"%s","value":"123456"}""".formatted(to, name);
        return HttpRequest.newBuilder(uri("/internal/mail"))
                .header("Content-Type", "application/json")
                .header("X-Service-Secret", secret)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static int status(HttpRequest request) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
}
