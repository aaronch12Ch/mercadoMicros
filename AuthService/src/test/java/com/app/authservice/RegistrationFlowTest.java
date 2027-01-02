package com.app.authservice;

import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

class RegistrationFlowTest extends AuthTestBase {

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
    void rejectsShortAndTooLongPasswords() throws Exception {
        assertThat(register("a@example.test", "short").statusCode()).isEqualTo(400);
        assertThat(register("b@example.test", "ñ".repeat(37)).statusCode()).isEqualTo(400);
        assertThat(register("c@example.test", "ñ".repeat(36)).statusCode()).isEqualTo(202);
    }
}
