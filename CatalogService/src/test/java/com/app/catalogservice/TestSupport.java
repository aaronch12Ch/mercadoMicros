package com.app.catalogservice;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.springframework.test.context.DynamicPropertyRegistry;

/** Lo que un servicio necesita a su alrededor: base de datos y quien firme los tokens. */
final class TestSupport {

    private static final RSAKey key = key();
    private static final HttpServer keys = publishKeys();

    private TestSupport() {
    }

    static void properties(DynamicPropertyRegistry registry) {
        var postgres = start();
        registry.add("DB_URL", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("DB_USERNAME", () -> "postgres");
        registry.add("DB_PASSWORD", () -> "postgres");
        registry.add("AUTH_URL", () -> "http://localhost:" + keys.getAddress().getPort());
        registry.add("JWT_ISSUER", () -> "test-issuer");
        registry.add("JWT_AUDIENCE", () -> "test-audience");
        registry.add("SERVICE_CLIENT_SECRET", () -> "service-test");
    }

    static String token(long userId, String role) {
        var claims = new JWTClaimsSet.Builder()
                .issuer("test-issuer").audience("test-audience").subject(String.valueOf(userId))
                .expirationTime(Date.from(Instant.now().plusSeconds(60)))
                .claim("roles", List.of(role)).claim("sessionId", "s").claim("accountVersion", 1)
                .build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims);
        try {
            token.sign(new RSASSASigner(key));
        } catch (JOSEException failure) {
            throw new IllegalStateException(failure);
        }
        return token.serialize();
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException failure) {
            throw new IllegalStateException("No se pudo arrancar PostgreSQL de prueba", failure);
        }
    }

    private static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048).keyID("test").generate();
        } catch (JOSEException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static HttpServer publishKeys() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            var body = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/.well-known/jwks.json", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
