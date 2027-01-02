package com.app.authservice;

import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class SignInFlowTest extends AuthTestBase {

    @Test
    void onlyHealthAndPublicRoutesAreOpen() throws Exception {
        assertThat(send("GET", "/actuator/health", null, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/anything", null, null).statusCode()).isEqualTo(401);
        assertThat(send("POST", "/api/v1/auth/logout", null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/.well-known/jwks.json", null, null).body()).contains("\"kid\"")
                .doesNotContain("\"d\"");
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
}
