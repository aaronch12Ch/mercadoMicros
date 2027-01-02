package com.app.marketservice;

import java.net.http.HttpRequest;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MarketDataFlowTest extends MarketTestBase {

    @Test
    void validatesAndReportsConflicts() throws Exception {
        var market = createMarket();
        var negative = "{\"name\":\"Sur\",\"deliveryFee\":-1}";
        assertThat(send("POST", "/api/v1/zones", negative, admin()).statusCode()).isEqualTo(400);
        var repeated = "{\"name\":\"Centro\",\"deliveryFee\":1}";
        assertThat(send("POST", "/api/v1/zones", repeated, admin()).statusCode()).isEqualTo(409);
        var zoneId = jdbc.sql("SELECT id FROM zones").query(Long.class).single();
        assertThat(send("DELETE", "/api/v1/zones/" + zoneId, null, admin()).statusCode()).isEqualTo(409);
        createStall(market, "1");
        assertThat(send("DELETE", "/api/v1/markets/" + market, null, admin()).statusCode()).isEqualTo(409);
        assertThat(send("POST", "/api/v1/stalls", stall(market, "1", null), admin()).statusCode()).isEqualTo(409);
    }

    @Test
    void aSecondSaveWithAnOldVersionIsRejected() throws Exception {
        var market = createMarket();
        var id = createStall(market, "1");
        var path = "/api/v1/stalls/" + id;
        assertThat(send("PUT", path, stall(market, "2", 0L), admin()).statusCode()).isEqualTo(200);
        assertThat(send("PUT", path, stall(market, "3", 0L), admin()).statusCode()).isEqualTo(409);
    }

    @Test
    void answersOtherServicesAboutStallsAndImages() throws Exception {
        var market = createMarket();
        var id = createStall(market, "1");
        jdbc.sql("UPDATE stalls SET image_url = 'http://cdn.test/images/a.webp'").update();
        var stalls = HttpRequest.newBuilder(uri("/internal/markets/" + market + "/stalls"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(stalls).body()).isEqualTo("[" + id + "]");
        var images = HttpRequest.newBuilder(uri("/internal/images/used"))
                .header("Content-Type", "application/json")
                .header("X-Service-Secret", "service-test")
                .POST(HttpRequest.BodyPublishers.ofString("[\"images/a.webp\",\"images/b.webp\"]"))
                .build();
        assertThat(send(images).body()).isEqualTo("[\"images/a.webp\"]");
        assertThat(send("POST", "/internal/images/used", "[]", admin()).statusCode()).isEqualTo(403);
    }

    @Test
    void keepsPresentationPhotosAndProtectsThemFromCleanup() throws Exception {
        var market = createMarket();
        var zone = jdbc.sql("SELECT zone_id FROM markets WHERE id = ?").param(market).query(Long.class).single();
        var photo = "\"http://cdn.test/images/c.webp\"";
        var body = "{\"zoneId\":" + zone + ",\"name\":\"Jamaica\",\"address\":\"Calle 1\"%s}";
        var path = "/api/v1/markets/" + market;

        var tooMany = String.join(",", java.util.Collections.nCopies(6, photo));
        assertThat(send("PUT", path, body.formatted(",\"photos\":[" + tooMany + "]"), admin()).statusCode())
                .isEqualTo(400);
        assertThat(send("PUT", path, body.formatted(",\"photos\":[" + photo + "]"), admin()).statusCode())
                .isEqualTo(204);
        // Guardar sin la lista no borra las fotos.
        assertThat(send("PUT", path, body.formatted(""), admin()).statusCode()).isEqualTo(204);
        assertThat(send("GET", path, null, null).body()).contains("\"photos\":[" + photo + "]");

        var stall = "{\"marketId\":" + market + ",\"name\":\"Don Beto\",\"number\":\"9\","
                + "\"imageUrl2\":\"http://cdn.test/images/d.webp\"}";
        assertThat(send("POST", "/api/v1/stalls", stall, admin()).statusCode()).isEqualTo(201);
        var images = HttpRequest.newBuilder(uri("/internal/images/used"))
                .header("Content-Type", "application/json")
                .header("X-Service-Secret", "service-test")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "[\"images/c.webp\",\"images/d.webp\",\"images/e.webp\"]"))
                .build();
        assertThat(send(images).body()).isEqualTo("[\"images/c.webp\",\"images/d.webp\"]");
    }

    @Test
    void tellsOrdersTheFeeAndWhichStallsAreOpen() throws Exception {
        var market = createMarket();
        var id = createStall(market, "1");
        var request = HttpRequest.newBuilder(uri("/internal/markets/" + market + "/ordering"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(request).body()).contains("\"deliveryFee\":25", "\"id\":" + id, "\"open\":false");
    }

    @Test
    void describesMarketsForCouriers() throws Exception {
        var market = createMarket();
        var stall = createStall(market, "7");
        var request = HttpRequest.newBuilder(uri("/internal/markets/" + market + "/summary"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(request).body()).contains("\"id\":" + stall, "\"number\":\"7\"", "\"address\"");
        var missing = HttpRequest.newBuilder(uri("/internal/zones/999999/markets"))
                .header("X-Service-Secret", "service-test").build();
        assertThat(send(missing).statusCode()).isEqualTo(404);
    }

    @Test
    void writesDownChangesAndKeepsThemWhileTheQueueIsDown() throws Exception {
        var market = createMarket();
        var stall = createStall(market, "31");
        var saved = jdbc.sql("SELECT payload::text FROM audit_outbox WHERE routing_key = 'audit.stall.created'"
                + " ORDER BY created_at DESC LIMIT 1").query(String.class).single();
        assertThat(saved).contains("\"authorRole\": \"ADMIN\"", "\"entityId\": " + stall, "\"number\": \"31\"");

        auditOutbox.publish();
        assertThat(jdbc.sql("SELECT count(*) FROM audit_outbox WHERE published_at IS NOT NULL")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void aNewStallIsHiddenFromClientsUntilItIsAuthorized() throws Exception {
        var market = createMarket();
        var stall = createStall(market, "1");
        var list = "/api/v1/stalls?marketId=" + market;
        assertThat(send("GET", list, null, null).body()).isEqualTo("[]");
        assertThat(send("GET", list, null, admin()).body()).contains("\"authorized\":false");

        var authorization = "/api/v1/stalls/" + stall + "/authorization";
        assertThat(send("PUT", authorization, null, token(2, "WORKER")).statusCode()).isEqualTo(403);
        assertThat(send("PUT", authorization, null, admin()).statusCode()).isEqualTo(204);
        assertThat(send("GET", list, null, null).body()).contains("\"authorized\":true");
    }
}
