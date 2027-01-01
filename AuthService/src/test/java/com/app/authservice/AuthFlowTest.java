package com.app.authservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.profiles.active=test", "spring.main.allow-bean-definition-overriding=true", "JWT_ISSUER=test-issuer", "JWT_AUDIENCE=test-audience",
        "ADMIN_EMAIL=admin@example.test", "ADMIN_INITIAL_PASSWORD=admin-test-password",
        "WEB_URL=http://web.example.test/", "NOTIFICATION_URL=http://localhost:1",
        "SERVICE_CLIENT_SECRET=service-test", "GATEWAY_SECRET=gateway-test"})
@Import(AuthFlowTest.Fakes.class)
class AuthFlowTest {

    private static final EmbeddedPostgres postgres = start();
    private static final String password = "client-test-password";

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
    private AccountRepository accounts;
    @Autowired
    private MutableClock clock;
    @Autowired
    private MemoryStore store;
    @Autowired
    private Mailbox mailbox;
    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private ConsentStorage consentStorage;

    @Autowired
    private ConsentArchive consentArchive;
    @Value("${local.server.port}")
    private int port;

    @BeforeEach
    void clean() {
        store.clear();
        mailbox.values.clear();
        mailbox.failing = false;
        mailbox.sentInsideTransaction = false;
        jdbc.sql("DELETE FROM users WHERE email <> 'admin@example.test'").update();
        jdbc.sql("DELETE FROM consents").update();
    }

    @Test
    void onlyHealthAndPublicRoutesAreOpen() throws Exception {
        assertThat(send("GET", "/actuator/health", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/anything", null, null).statusCode()).isEqualTo(401);
        assertThat(send("POST", "/api/v1/auth/logout", null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/.well-known/jwks.json", null, null).body()).contains("\"kid\"")
                .doesNotContain("\"d\"");
    }

    @Test
    void registersConfirmsAndSignsIn() throws Exception {
        assertThat(register("ana@example.test").statusCode()).isEqualTo(202);
        var link = mailbox.last();
        assertThat(link).startsWith("http://web.example.test/activar#");
        assertThat(login("ana@example.test", password).statusCode()).isEqualTo(401);

        var activation = "{\"token\":\"" + link.substring(link.indexOf('#') + 1) + "\"}";
        assertThat(send("POST", "/api/v1/auth/activate", activation, null).statusCode()).isEqualTo(204);
        assertThat(send("POST", "/api/v1/auth/activate", activation, null).statusCode()).isEqualTo(410);

        var session = signIn("ana@example.test", password);
        assertThat(session).contains("\"expiresInSeconds\":630", "\"renewalsLeft\":2", "CLIENT");
    }

    @Test
    void keepsProofOfWhoAcceptedTheTerms() throws Exception {
        register("ana@example.test");
        register("ana@example.test");

        var proof = jdbc.sql("SELECT email, version, ip, accepted_at IS NOT NULL AS dated FROM consents").query()
                .listOfRows();
        assertThat(proof).hasSize(1);
        assertThat(proof.get(0)).containsEntry("email", "ana@example.test").containsEntry("version", "2026-12-31")
                .containsEntry("dated", true);
        assertThat((String) proof.get(0).get("ip")).isNotBlank();
    }

    @Test
    void savesOneFilePerAcceptanceAndRetriesWhenStorageFails() throws Exception {
        when(consentStorage.enabled()).thenReturn(true);
        doThrow(new IllegalStateException()).doNothing().when(consentStorage).put(anyString(), anyString());
        register("ana@example.test");

        consentArchive.archivePending();
        consentArchive.archivePending();
        consentArchive.archivePending();

        var content = ArgumentCaptor.forClass(String.class);
        var key = ArgumentCaptor.forClass(String.class);
        Mockito.verify(consentStorage, times(2)).put(key.capture(), content.capture());
        assertThat(key.getValue()).startsWith("consents/2026-12-31/").doesNotContain("ana");
        assertThat(content.getValue()).contains("Correo: ana@example.test", "Dirección IP:", "Aviso de privacidad",
                "Términos de uso");
    }

    @Test
    void doesNotRegisterWithoutAcceptingTheCurrentTerms() throws Exception {
        var body = """
                {"name":"Ana","email":"ana@example.test","phone":"5512345678","password":"%s"%s}""";
        for (var accepted : new String[] {"", ",\"acceptedTerms\":\"2000-01-01\""}) {
            var response = send("POST", "/api/v1/auth/register", body.formatted(password, accepted), null);
            assertThat(response.statusCode()).isEqualTo(400);
        }
        assertThat(jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void registeringAgainRevealsAndChangesNothing() throws Exception {
        register("ana@example.test");
        var again = register("ana@example.test");
        assertThat(again.statusCode()).isEqualTo(202);
        assertThat(mailbox.values).hasSize(1);
    }

    @Test
    void anExpiredLinkDoesNotActivate() throws Exception {
        register("ana@example.test");
        var token = mailbox.last().substring(mailbox.last().indexOf('#') + 1);
        clock.advance(Duration.ofHours(49));
        assertThat(send("POST", "/api/v1/auth/activate", "{\"token\":\"" + token + "\"}", null).statusCode())
                .isEqualTo(410);
    }

    @Test
    void limitsRegistrationsPerAddressWithoutBlockingSignIn() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(register("p" + i + "@example.test").statusCode()).isEqualTo(202);
        }
        var blocked = register("p10@example.test");
        assertThat(blocked.statusCode()).isEqualTo(429);
        assertThat(blocked.headers().firstValue("Retry-After")).isPresent();
        assertThat(mailbox.values).hasSize(10);
        assertThat(login("admin@example.test", "admin-test-password").statusCode()).isEqualTo(200);

        clock.advance(Duration.ofMinutes(61));
        assertThat(register("p10@example.test").statusCode()).isEqualTo(202);
    }

    @Test
    void manyLookupsAtOnceDoNotExhaustTheConnectionPool() throws Exception {
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var lookups = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 40; i++) {
                lookups.add(threads.submit(() -> accounts.findByEmail("admin@example.test").isPresent()));
            }
            for (var lookup : lookups) {
                assertThat(lookup.get(20, TimeUnit.SECONDS)).isTrue();
            }
        }
    }

    @Test
    void theApiOnlyAnswersToTheGateway() throws Exception {
        var direct = HttpRequest.newBuilder(uri("/api/v1/auth/login")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(credentials("admin@example.test", "admin-test-password")))
                .build();
        assertThat(send(direct).statusCode()).isEqualTo(403);
        assertThat(send(HttpRequest.newBuilder(uri("/actuator/health")).build()).statusCode()).isEqualTo(200);
    }

    @Test
    void oneMailboxCannotBeFloodedWithVariants() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(register("eva+" + i + "@example.test").statusCode()).isEqualTo(202);
        }
        assertThat(register("eva+3@example.test").statusCode()).isEqualTo(429);
        assertThat(mailbox.values).hasSize(3);
    }

    @Test
    void registrationSendsTheMailOutsideTheTransactionAndCanBeRetried() throws Exception {
        mailbox.failing = true;
        assertThat(register("ana@example.test").statusCode()).isEqualTo(503);
        mailbox.failing = false;
        assertThat(register("ana@example.test").statusCode()).isEqualTo(202);
        assertThat(mailbox.values).hasSize(1);
        assertThat(mailbox.sentInsideTransaction).isFalse();
    }

    @Test
    void anOldAccountVersionDoesNotOverwriteARevocation() throws Exception {
        var token = field(signIn("admin@example.test", "admin-test-password"), "token");
        var id = jdbc.sql("SELECT id FROM users WHERE email = 'admin@example.test'").query(Long.class).single();
        store.put("account:version:" + id, "999", Duration.ofHours(1));
        assertThat(renew(token)).isEqualTo(200);
        assertThat(store.get("account:version:" + id)).hasValue("999");
    }

    @Test
    void rejectsShortAndTooLongPasswords() throws Exception {
        assertThat(register("a@example.test", "short").statusCode()).isEqualTo(400);
        assertThat(register("b@example.test", "ñ".repeat(37)).statusCode()).isEqualTo(400);
        assertThat(register("c@example.test", "ñ".repeat(36)).statusCode()).isEqualTo(202);
    }

    @Test
    void panelSessionsRenewTwiceAndCloseTogether() throws Exception {
        var session = signIn("admin@example.test", "admin-test-password");
        assertThat(session).contains("\"expiresInSeconds\":630", "\"renewalsLeft\":2");
        var first = field(session, "token");
        var second = field(send("POST", "/api/v1/auth/session/renew", null, first).body(), "token");
        var third = send("POST", "/api/v1/auth/session/renew", null, second).body();
        assertThat(third).contains("\"renewalsLeft\":0");
        var last = field(third, "token");
        assertThat(send("POST", "/api/v1/auth/session/renew", null, last).statusCode()).isEqualTo(403);

        assertThat(send("POST", "/api/v1/auth/logout", null, last).statusCode()).isEqualTo(204);
        assertThat(send("POST", "/api/v1/auth/session/renew", null, first).statusCode()).isEqualTo(401);
    }

    @Test
    void rejectsExpiredAlteredAndOutdatedTokens() throws Exception {
        var token = field(signIn("admin@example.test", "admin-test-password"), "token");
        var altered = token.substring(0, token.length() - 6) + "AAAAAA";
        assertThat(renew(altered)).isEqualTo(401);

        jdbc.sql("UPDATE users SET account_version = account_version + 1").update();
        assertThat(renew(token)).isEqualTo(401);

        var fresh = field(signIn("admin@example.test", "admin-test-password"), "token");
        clock.advance(Duration.ofSeconds(631));
        assertThat(renew(fresh)).isEqualTo(401);
    }

    @Test
    void blocksAfterThreeWrongPasswordsForThatAddressOnly() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(login("admin@example.test", "wrong-password-here").statusCode()).isEqualTo(401);
        }
        var blocked = login("admin@example.test", "admin-test-password");
        assertThat(blocked.statusCode()).isEqualTo(429);
        assertThat(blocked.headers().firstValue("Retry-After")).isPresent();

        var elsewhere = HttpRequest.newBuilder(uri("/api/v1/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-Gateway-Secret", "gateway-test")
                .header("X-Client-Ip", "203.0.113.7")
                .POST(HttpRequest.BodyPublishers.ofString(
                        credentials("admin@example.test", "admin-test-password")))
                .build();
        assertThat(send(elsewhere).statusCode()).isEqualTo(200);

        clock.advance(Duration.ofMinutes(16));
        assertThat(login("admin@example.test", "admin-test-password").statusCode()).isEqualTo(200);
    }

    @Test
    void aCodeDiesAfterFiveErrors() throws Exception {
        var challenge = field(login("admin@example.test", "admin-test-password").body(), "challengeId");
        var code = mailbox.last();
        var wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            assertThat(verify(challenge, wrong).statusCode()).isEqualTo(401);
        }
        assertThat(verify(challenge, code).statusCode()).isEqualTo(410);
    }

    @Test
    void aCodeIsSingleUseAndExpires() throws Exception {
        var challenge = field(login("admin@example.test", "admin-test-password").body(), "challengeId");
        assertThat(verify(challenge, mailbox.last()).statusCode()).isEqualTo(200);
        assertThat(verify(challenge, mailbox.last()).statusCode()).isEqualTo(410);

        var second = field(login("admin@example.test", "admin-test-password").body(), "challengeId");
        clock.advance(Duration.ofMinutes(11));
        assertThat(verify(second, mailbox.last()).statusCode()).isEqualTo(410);
    }

    @Test
    void sendsAtMostFiveCodes() throws Exception {
        var challenge = field(login("admin@example.test", "admin-test-password").body(), "challengeId");
        var body = "{\"challengeId\":\"" + challenge + "\"}";
        for (int i = 0; i < 4; i++) {
            assertThat(send("POST", "/api/v1/auth/login/resend", body, null).statusCode()).isEqualTo(204);
        }
        assertThat(send("POST", "/api/v1/auth/login/resend", body, null).statusCode()).isEqualTo(429);
    }

    @Test
    void recoveryDoesNotRevealAccountsAndClosesSessions() throws Exception {
        var admin = adminToken();
        invite(admin, "bea@example.test", "WORKER");
        activate(lastToken(), password);
        var session = field(signIn("bea@example.test", password), "token");
        mailbox.values.clear();

        var unknown = recover("nobody@example.test");
        var known = recover("bea@example.test");
        assertThat(known.statusCode()).isEqualTo(202).isEqualTo(unknown.statusCode());
        assertThat(known.body()).isEqualTo(unknown.body());
        assertThat(mailbox.values).hasSize(1);

        var token = lastToken();
        assertThat(activate(token, null).statusCode()).isEqualTo(400);
        assertThat(activate(token, "another-long-password").statusCode()).isEqualTo(204);
        assertThat(activate(token, "another-long-password").statusCode()).isEqualTo(410);
        assertThat(renew(session)).isEqualTo(401);
        assertThat(login("bea@example.test", password).statusCode()).isEqualTo(401);
        assertThat(login("bea@example.test", "another-long-password").statusCode()).isEqualTo(200);
    }

    @Test
    void sendsAtMostThreeRecoveriesPerHourAndTheyExpire() throws Exception {
        for (int i = 0; i < 5; i++) {
            recover("admin@example.test");
        }
        assertThat(mailbox.values).hasSize(3);
        clock.advance(Duration.ofMinutes(31));
        assertThat(activate(lastToken(), "another-long-password").statusCode()).isEqualTo(410);
    }

    @Test
    void changingThePasswordClosesSessionsAndPendingCodes() throws Exception {
        var admin = adminToken();
        invite(admin, "bea@example.test", "WORKER");
        activate(lastToken(), password);
        var session = field(signIn("bea@example.test", password), "token");
        var pending = field(login("bea@example.test", password).body(), "challengeId");
        var code = mailbox.last();

        var wrong = "{\"currentPassword\":\"not-the-password\",\"newPassword\":\"another-long-password\"}";
        assertThat(send("PUT", "/api/v1/auth/password", wrong, session).statusCode()).isEqualTo(400);
        var right = wrong.replace("not-the-password", password);
        assertThat(send("PUT", "/api/v1/auth/password", right, session).statusCode()).isEqualTo(204);
        assertThat(renew(session)).isEqualTo(401);
        assertThat(verify(pending, code).statusCode()).isEqualTo(410);
    }

    @Test
    void onlyAdministratorsManageUsers() throws Exception {
        var admin = adminToken();
        for (var role : List.of("WORKER", "COURIER")) {
            var email = role.toLowerCase() + "@example.test";
            invite(admin, email, role);
            activate(lastToken(), password);
            assertDenied(field(signIn(email, password), "token"), 403);
        }
        register("ana@example.test");
        activate(lastToken(), null);
        assertDenied(field(signIn("ana@example.test", password), "token"), 403);
        assertDenied(null, 401);
        assertThat(send("GET", "/api/v1/users", null, admin).body())
                .contains("worker@example.test", "\"main\":true").doesNotContain("password");
    }

    @Test
    void invitationsAreValidatedAndCanBeResent() throws Exception {
        var admin = adminToken();
        assertThat(invite(admin, "c@example.test", "CLIENT").statusCode()).isEqualTo(400);
        var created = invite(admin, "bea@example.test", "WORKER");
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(invite(admin, "bea@example.test", "WORKER").statusCode()).isEqualTo(409);

        var first = lastToken();
        var id = number(created.body());
        assertThat(send("POST", "/api/v1/users/" + id + "/invitation", null, admin).statusCode()).isEqualTo(204);
        assertThat(activate(first, password).statusCode()).isEqualTo(410);
        assertThat(activate(lastToken(), password).statusCode()).isEqualTo(204);
        assertThat(send("POST", "/api/v1/users/" + id + "/invitation", null, admin).statusCode()).isEqualTo(409);
    }

    @Test
    void noAccountIsCreatedIfTheInvitationCannotBeSent() throws Exception {
        var admin = adminToken();
        mailbox.failing = true;
        assertThat(invite(admin, "bea@example.test", "WORKER").statusCode()).isEqualTo(503);
        assertThat(jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void roleChangesAndDeletionCloseSessions() throws Exception {
        var admin = adminToken();
        var created = invite(admin, "bea@example.test", "ADMIN");
        var id = number(created.body());
        activate(lastToken(), password);
        var other = field(signIn("bea@example.test", password), "token");
        var mainId = jdbc.sql("SELECT id FROM users WHERE email = 'admin@example.test'").query(Long.class).single();

        assertThat(send("DELETE", "/api/v1/users/" + mainId, null, other).statusCode()).isEqualTo(403);
        assertThat(send("DELETE", "/api/v1/users/" + id, null, other).statusCode()).isEqualTo(403);
        var role = "{\"role\":\"WORKER\"}";
        assertThat(send("PUT", "/api/v1/users/" + id + "/role", role, admin).statusCode()).isEqualTo(204);
        assertThat(renew(other)).isEqualTo(401);

        var again = field(signIn("bea@example.test", password), "token");
        assertThat(send("DELETE", "/api/v1/users/" + id, null, admin).statusCode()).isEqualTo(204);
        assertThat(renew(again)).isEqualTo(401);
        assertThat(send("DELETE", "/api/v1/users/" + id, null, admin).statusCode()).isEqualTo(404);
    }

    @Test
    void anAdministratorCanUnlockAnAccount() throws Exception {
        var admin = adminToken();
        var id = number(invite(admin, "bea@example.test", "WORKER").body());
        activate(lastToken(), password);
        for (int i = 0; i < 3; i++) {
            login("bea@example.test", "wrong-password-here");
        }
        assertThat(login("bea@example.test", password).statusCode()).isEqualTo(429);
        assertThat(send("PUT", "/api/v1/users/" + id + "/unlock", null, admin).statusCode()).isEqualTo(204);
        assertThat(login("bea@example.test", password).statusCode()).isEqualTo(200);
    }

    @Test
    void theInternalQueryNeedsTheServiceSecret() throws Exception {
        var id = jdbc.sql("SELECT id FROM users").query(Long.class).single();
        var path = "/internal/users/" + id;
        assertThat(send("GET", path, null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", path, null, adminToken()).statusCode()).isEqualTo(403);
        var request = HttpRequest.newBuilder(uri(path)).header("X-Service-Secret", "service-test").build();
        assertThat(send(request).body()).isEqualTo("{\"roles\":[\"ADMIN\"]}");
        // La auditoría pide aquí el nombre de quien hizo cada cambio.
        var author = HttpRequest.newBuilder(uri(path + "/author")).header("X-Service-Secret", "service-test").build();
        assertThat(send(author).body()).contains("\"email\":\"admin@example.test\"");
        assertThat(send("GET", path + "/author", null, adminToken()).statusCode()).isEqualTo(403);
    }

    private String adminToken() throws Exception {
        return field(signIn("admin@example.test", "admin-test-password"), "token");
    }

    private HttpResponse<String> invite(String token, String email, String role) throws Exception {
        var body = """
                {"name":"Bea","email":"%s","role":"%s"}""".formatted(email, role);
        return send("POST", "/api/v1/users", body, token);
    }

    private HttpResponse<String> activate(String token, String secret) throws Exception {
        var extra = secret == null ? "" : ",\"password\":\"" + secret + "\"";
        return send("POST", "/api/v1/auth/activate", "{\"token\":\"" + token + "\"" + extra + "}", null);
    }

    private HttpResponse<String> recover(String email) throws Exception {
        return send("POST", "/api/v1/auth/password/recover", "{\"email\":\"" + email + "\"}", null);
    }

    private String lastToken() {
        return mailbox.last().substring(mailbox.last().indexOf('#') + 1);
    }

    private void assertDenied(String token, int status) throws Exception {
        var role = "{\"role\":\"ADMIN\"}";
        assertThat(send("GET", "/api/v1/users", null, token).statusCode()).isEqualTo(status);
        assertThat(invite(token, "x@example.test", "ADMIN").statusCode()).isEqualTo(status);
        assertThat(send("POST", "/api/v1/users/1/invitation", null, token).statusCode()).isEqualTo(status);
        assertThat(send("PUT", "/api/v1/users/1/role", role, token).statusCode()).isEqualTo(status);
        assertThat(send("PUT", "/api/v1/users/1/unlock", null, token).statusCode()).isEqualTo(status);
        assertThat(send("DELETE", "/api/v1/users/1", null, token).statusCode()).isEqualTo(status);
    }

    private static long number(String json) {
        var match = Pattern.compile("\"id\":([0-9]+)").matcher(json);
        assertThat(match.find()).isTrue();
        return Long.parseLong(match.group(1));
    }

    private HttpResponse<String> register(String email) throws Exception {
        return register(email, password);
    }

    private HttpResponse<String> register(String email, String secret) throws Exception {
        var body = """
                {"name":"Ana","email":"%s","phone":"5512345678","password":"%s","acceptedTerms":"2026-12-31"}"""
                .formatted(email, secret);
        return send("POST", "/api/v1/auth/register", body, null);
    }

    private static String credentials(String email, String secret) {
        return """
                {"email":"%s","password":"%s","deviceId":"pruebas"}""".formatted(email, secret);
    }

    private HttpResponse<String> login(String email, String secret) throws Exception {
        return send("POST", "/api/v1/auth/login", credentials(email, secret), null);
    }

    private HttpResponse<String> verify(String challenge, String code) throws Exception {
        var body = """
                {"challengeId":"%s","code":"%s","deviceId":"pruebas"}""".formatted(challenge, code);
        return send("POST", "/api/v1/auth/login/verify", body, null);
    }

    @Test
    void aClientUsesAtMostTwoPhones() throws Exception {
        register("ana@example.test");
        var link = mailbox.last();
        send("POST", "/api/v1/auth/activate", "{\"token\":\"" + link.substring(link.indexOf('#') + 1) + "\"}", null);

        var first = signIn("ana@example.test", password);
        var firstPhone = field(first, "deviceToken");
        logout(field(first, "token"));
        var other = signIn("ana@example.test", password);
        var second = field(other, "deviceToken");
        logout(field(other, "token"));

        // En un teléfono ya confirmado no se pide código.
        var known = withDevice("ana@example.test", firstPhone);
        assertThat(known).contains("\"token\"").doesNotContain("challengeId");
        var token = field(known, "token");
        var list = send("GET", "/api/v1/auth/devices", null, token).body();
        assertThat(list).contains("\"current\":true", "\"current\":false");
        var current = Pattern.compile("\"id\":([0-9]+)[^}]*\"current\":true").matcher(list);
        assertThat(current.find()).isTrue();
        var removed = Long.parseLong(current.group(1));
        logout(token);

        // El tercero tiene que quitar uno, con el mismo código.
        var challenge = field(login("ana@example.test", password).body(), "challengeId");
        var code = mailbox.last();
        var full = verify(challenge, code).body();
        assertThat(full).contains("\"devices\"").doesNotContain("\"token\"");
        var replaced = send("POST", "/api/v1/auth/login/verify",
                "{\"challengeId\":\"%s\",\"code\":\"%s\",\"replaceDeviceId\":%d,\"deviceId\":\"pruebas\"}"
                        .formatted(challenge, code, removed), null).body();
        assertThat(replaced).contains("\"deviceToken\"");
        logout(field(replaced, "token"));

        // El que se quitó vuelve a necesitar código; el otro sigue entrando solo.
        assertThat(withDevice("ana@example.test", firstPhone)).contains("challengeId");
        var again = withDevice("ana@example.test", second);
        assertThat(again).contains("\"token\"");

        // Quitar el teléfono que se está usando cierra su sesión.
        var signedIn = field(again, "token");
        var mine = Pattern.compile("\"id\":([0-9]+)[^}]*\"current\":true")
                .matcher(send("GET", "/api/v1/auth/devices", null, signedIn).body());
        assertThat(mine.find()).isTrue();
        assertThat(send("DELETE", "/api/v1/auth/devices/" + mine.group(1), null, signedIn).statusCode()).isEqualTo(204);
        assertDenied(signedIn, 401);

        // A los 30 días se vuelve a pedir el código.
        clock.advance(Duration.ofDays(31));
        assertThat(withDevice("ana@example.test", field(replaced, "deviceToken"))).contains("challengeId");
    }

    @Test
    void anAccountHasOnlyOneOpenSession() throws Exception {
        register("ana@example.test");
        var link = mailbox.last();
        send("POST", "/api/v1/auth/activate", "{\"token\":\"" + link.substring(link.indexOf('#') + 1) + "\"}", null);
        var first = field(signIn("ana@example.test", password), "token");

        // Otro aparato no entra, y ni siquiera se le manda código.
        var sent = mailbox.values.size();
        var blocked = from("otro", "ana@example.test");
        assertThat(blocked.statusCode()).isEqualTo(409);
        assertThat(blocked.body()).contains("Sesión activa");
        assertThat(mailbox.values).hasSize(sent);

        // El mismo aparato vuelve a entrar y su sesión anterior se cierra.
        var second = field(signIn("ana@example.test", password), "token");
        assertThat(renew(first)).isEqualTo(401);

        // Al salir, o al vencer, el otro ya puede.
        logout(second);
        assertThat(from("otro", "ana@example.test").statusCode()).isEqualTo(200);
        signIn("ana@example.test", password);
        clock.advance(Duration.ofSeconds(631));
        assertThat(from("otro", "ana@example.test").statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> from(String device, String email) throws Exception {
        return send("POST", "/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"%s\",\"deviceId\":\"%s\"}"
                .formatted(email, password, device), null);
    }

    private void logout(String token) throws Exception {
        assertThat(send("POST", "/api/v1/auth/logout", null, token).statusCode()).isEqualTo(204);
    }

    private String withDevice(String email, String device) throws Exception {
        return send("POST", "/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"%s\",\"deviceToken\":\"%s\",\"deviceId\":\"pruebas\"}"
                .formatted(email, password, device), null).body();
    }

    private String signIn(String email, String secret) throws Exception {
        var challenge = field(login(email, secret).body(), "challengeId");
        return verify(challenge, mailbox.last()).body();
    }

    private int renew(String token) throws Exception {
        return send("POST", "/api/v1/auth/session/renew", null, token).statusCode();
    }

    private static String field(String json, String name) {
        var match = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
        assertThat(match.find()).as("campo %s en la respuesta", name).isTrue();
        return match.group(1);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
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

    private static HttpResponse<String> send(HttpRequest request) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException failure) {
            throw new IllegalStateException("No se pudo arrancar PostgreSQL de prueba", failure);
        }
    }
}
