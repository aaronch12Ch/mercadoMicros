package com.app.authservice;

import com.app.authservice.exception.ApiException;
import com.app.authservice.repository.AccountRepository;
import com.app.authservice.service.ConsentArchive;
import com.app.authservice.service.ConsentStorage;
import com.app.authservice.service.Notifier;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.profiles.active=test", "spring.main.allow-bean-definition-overriding=true", "JWT_ISSUER=test-issuer", "JWT_AUDIENCE=test-audience",
        "ADMIN_EMAIL=admin@example.test", "ADMIN_INITIAL_PASSWORD=admin-test-password",
        "WEB_URL=http://web.example.test/", "NOTIFICATION_URL=http://localhost:1",
        "SERVICE_CLIENT_SECRET=service-test", "GATEWAY_SECRET=gateway-test"})
@Import(AuthTestBase.Fakes.class)
abstract class AuthTestBase {

    static final EmbeddedPostgres postgres = start();

    static final String password = "client-test-password";

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        MemoryStore testStore(MutableClock clock) {
            return new MemoryStore(clock);
        }

        // Sustituye al ejecutor en segundo plano para que la prueba no tenga que esperar.
        @Bean("background")
        Executor background() {
            return Runnable::run;
        }

        @Bean
        @Primary
        Mailbox testMailbox() {
            return new Mailbox();
        }
    }

    static class Mailbox implements Notifier {

        final List<String> values = new ArrayList<>();

        boolean failing;
        boolean sentInsideTransaction;

        @Override
        public void send(Kind kind, String email, String name, String value) {
            if (failing) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Sin correo");
            }
            sentInsideTransaction |= TransactionSynchronizationManager.isActualTransactionActive();
            values.add(value);
        }

        String last() {
            return values.getLast();
        }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("DB_USERNAME", () -> "postgres");
        registry.add("DB_PASSWORD", () -> "postgres");
    }

    @Autowired
    AccountRepository accounts;

    @Autowired
    MutableClock clock;

    @Autowired
    MemoryStore store;

    @Autowired
    Mailbox mailbox;

    @Autowired
    JdbcClient jdbc;

    @MockitoBean
    ConsentStorage consentStorage;

    @Autowired
    ConsentArchive consentArchive;

    @Value("${local.server.port}")
    int port;

    @BeforeEach
    void clean() {
        store.clear();
        mailbox.values.clear();
        mailbox.failing = false;
        mailbox.sentInsideTransaction = false;
        jdbc.sql("DELETE FROM users WHERE email <> 'admin@example.test'").update();
        jdbc.sql("DELETE FROM consents").update();
    }

    String adminToken() throws Exception {
        return field(signIn("admin@example.test", "admin-test-password"), "token");
    }

    HttpResponse<String> invite(String token, String email, String role) throws Exception {
        var body = """
                {"name":"Bea","email":"%s","role":"%s"}""".formatted(email, role);
        return send("POST", "/api/v1/users", body, token);
    }

    HttpResponse<String> activate(String token, String secret) throws Exception {
        var extra = secret == null ? "" : ",\"password\":\"" + secret + "\"";
        return send("POST", "/api/v1/auth/activate", "{\"token\":\"" + token + "\"" + extra + "}", null);
    }

    HttpResponse<String> recover(String email) throws Exception {
        return send("POST", "/api/v1/auth/password/recover", "{\"email\":\"" + email + "\"}", null);
    }

    String lastToken() {
        return mailbox.last().substring(mailbox.last().indexOf('#') + 1);
    }

    void assertDenied(String token, int status) throws Exception {
        var role = "{\"role\":\"ADMIN\"}";
        assertThat(send("GET", "/api/v1/users", null, token).statusCode()).isEqualTo(status);
        assertThat(invite(token, "x@example.test", "ADMIN").statusCode()).isEqualTo(status);
        assertThat(send("POST", "/api/v1/users/1/invitation", null, token).statusCode()).isEqualTo(status);
        assertThat(send("PUT", "/api/v1/users/1/role", role, token).statusCode()).isEqualTo(status);
        assertThat(send("PUT", "/api/v1/users/1/unlock", null, token).statusCode()).isEqualTo(status);
        assertThat(send("DELETE", "/api/v1/users/1", null, token).statusCode()).isEqualTo(status);
    }

    static long number(String json) {
        var match = Pattern.compile("\"id\":([0-9]+)").matcher(json);
        assertThat(match.find()).isTrue();
        return Long.parseLong(match.group(1));
    }

    HttpResponse<String> register(String email) throws Exception {
        return register(email, password);
    }

    HttpResponse<String> register(String email, String secret) throws Exception {
        var body = """
                {"name":"Ana","email":"%s","phone":"5512345678","password":"%s","acceptedTerms":"2026-12-31"}"""
                .formatted(email, secret);
        return send("POST", "/api/v1/auth/register", body, null);
    }

    static String credentials(String email, String secret) {
        return """
                {"email":"%s","password":"%s","deviceId":"pruebas"}""".formatted(email, secret);
    }

    HttpResponse<String> login(String email, String secret) throws Exception {
        return send("POST", "/api/v1/auth/login", credentials(email, secret), null);
    }

    HttpResponse<String> verify(String challenge, String code) throws Exception {
        var body = """
                {"challengeId":"%s","code":"%s","deviceId":"pruebas"}""".formatted(challenge, code);
        return send("POST", "/api/v1/auth/login/verify", body, null);
    }

    HttpResponse<String> from(String device, String email) throws Exception {
        return send("POST", "/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"%s\",\"deviceId\":\"%s\"}"
                .formatted(email, password, device), null);
    }

    void logout(String token) throws Exception {
        assertThat(send("POST", "/api/v1/auth/logout", null, token).statusCode()).isEqualTo(204);
    }

    String withDevice(String email, String device) throws Exception {
        return send("POST", "/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"%s\",\"deviceToken\":\"%s\",\"deviceId\":\"pruebas\"}"
                .formatted(email, password, device), null).body();
    }

    String signIn(String email, String secret) throws Exception {
        var challenge = field(login(email, secret).body(), "challengeId");
        return verify(challenge, mailbox.last()).body();
    }

    int renew(String token) throws Exception {
        return send("POST", "/api/v1/auth/session/renew", null, token).statusCode();
    }

    static String field(String json, String name) {
        var match = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
        assertThat(match.find()).as("campo %s en la respuesta", name).isTrue();
        return match.group(1);
    }

    URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
        var request = HttpRequest.newBuilder(uri(path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (path.startsWith("/api/")) {
            request.header("X-Gateway-Secret", "gateway-test");
        }
        return send(request.build());
    }

    static HttpResponse<String> send(HttpRequest request) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException failure) {
            throw new IllegalStateException("No se pudo arrancar PostgreSQL de prueba", failure);
        }
    }
}
