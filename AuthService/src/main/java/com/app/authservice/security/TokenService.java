package com.app.authservice.security;

import com.app.authservice.config.AppProperties;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

@Component
public class TokenService {

    private final AppProperties properties;
    private final Clock clock;
    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final Map<String, Object> publicKeys;

    TokenService(AppProperties properties, Clock clock, Environment environment) throws GeneralSecurityException {
        this.properties = properties;
        this.clock = clock;
        var privateKey = loadKey(properties.jwtPrivateKey(), environment);
        var publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
        var key = new RSAKey.Builder(publicKey).privateKey(privateKey).keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256).keyID("main").build();
        encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        publicKeys = new JWKSet(key.toPublicJWK()).toJSONObject();

        decoder = NimbusJwtDecoder.withPublicKey(publicKey).build();
        var time = new JwtTimestampValidator(Duration.ZERO);
        time.setClock(clock);
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                values -> values != null && values.contains(properties.audience()));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                time, new JwtIssuerValidator(properties.issuer()), audience));
    }

    /**
     * Firma un token de sesión.
     * @param userId usuario.
     * @param roles roles.
     * @param sessionId sesión.
     * @param accountVersion versión de la cuenta.
     * @param renewalsLeft renovaciones que quedan.
     * @param expiresAt cuándo vence.
     * @return el token.
     */
    public String issue(long userId, List<String> roles, String sessionId, int accountVersion, int renewalsLeft,
            Instant expiresAt) {
        var claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .subject(String.valueOf(userId))
                .issuedAt(clock.instant())
                .expiresAt(expiresAt)
                .claim("roles", roles)
                .claim("sessionId", sessionId)
                .claim("accountVersion", accountVersion)
                .claim("renewalsLeft", renewalsLeft)
                .build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    /**
     * @param token token recibido.
     * @return su contenido; lanza error si no es válido.
     */
    public Jwt decode(String token) {
        return decoder.decode(token);
    }

    /** @return la llave pública. */
    public Map<String, Object> publicKeys() {
        return publicKeys;
    }

    /**
     * @param configured llave privada configurada.
     * @param environment ambiente (en local o pruebas se genera una).
     * @return la llave privada.
     */
    private static RSAPrivateCrtKey loadKey(String configured, Environment environment)
            throws GeneralSecurityException {
        if (configured == null || configured.isBlank()) {
            if (!environment.acceptsProfiles(Profiles.of("local", "test"))) {
                throw new IllegalStateException("Falta la variable JWT_PRIVATE_KEY");
            }
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return (RSAPrivateCrtKey) generator.generateKeyPair().getPrivate();
        }
        // Acepta PEM en varias líneas, en una sola o solo el base64.
        var body = Arrays.stream(configured.replace("\\n", "\n").split("-----[A-Z ]+-----"))
                .reduce("", String::concat).replaceAll("\\s", "");
        var spec = new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body));
        return (RSAPrivateCrtKey) KeyFactory.getInstance("RSA").generatePrivate(spec);
    }
}
