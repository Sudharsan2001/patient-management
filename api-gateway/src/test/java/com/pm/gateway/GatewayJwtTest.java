package com.pm.gateway;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.oauth2.jwt.*;
import static org.junit.jupiter.api.Assertions.*;

class GatewayJwtTest {
    private static KeyPair trusted;
    private static ReactiveJwtDecoder decoder;

    @BeforeAll
    static void setup() throws Exception {
        trusted = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var encoded = Base64.getMimeEncoder().encodeToString(trusted.getPublic().getEncoded());
        String pem = String.join(System.lineSeparator(), "-----BEGIN PUBLIC KEY-----",
                encoded, "-----END PUBLIC KEY-----", "");
        var resource = new ByteArrayResource(pem.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        decoder = new GatewayConfiguration().decoder(resource, "test-issuer", "patient-api");
    }

    @Test
    void acceptsValidToken() {
        assertEquals("user@example.test", decoder.decode(token(trusted, "patient-api", 60)).block().getSubject());
    }

    @Test
    void rejectsExpiredToken() {
        assertThrows(JwtException.class, () -> decoder.decode(token(trusted, "patient-api", -10)).block());
    }

    @Test
    void rejectsUntrustedSignatureAndWrongAudience() throws Exception {
        KeyPair foreign = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        assertThrows(JwtException.class, () -> decoder.decode(token(foreign, "patient-api", 60)).block());
        assertThrows(JwtException.class, () -> decoder.decode(token(trusted, "other-api", 60)).block());
    }

    private static String token(KeyPair keys, String audience, long lifetime) {
        var key = new RSAKey.Builder((RSAPublicKey) keys.getPublic()).privateKey(keys.getPrivate()).build();
        var encoder = new NimbusJwtEncoder((selector, context) -> selector.select(new JWKSet(key)));
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().subject("user@example.test").issuer("test-issuer")
                .audience(List.of(audience)).issuedAt(now.minusSeconds(120)).expiresAt(now.plusSeconds(lifetime)).build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }
}
