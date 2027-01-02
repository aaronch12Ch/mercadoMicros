package com.app.authservice;

import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AccountFlowTest extends AuthTestBase {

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
    void anOldAccountVersionDoesNotOverwriteARevocation() throws Exception {
        var token = field(signIn("admin@example.test", "admin-test-password"), "token");
        var id = jdbc.sql("SELECT id FROM users WHERE email = 'admin@example.test'").query(Long.class).single();
        store.put("account:version:" + id, "999", Duration.ofHours(1));
        assertThat(renew(token)).isEqualTo(200);
        assertThat(store.get("account:version:" + id)).hasValue("999");
    }
}
