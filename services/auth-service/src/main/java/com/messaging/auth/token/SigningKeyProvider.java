package com.messaging.auth.token;

import com.messaging.auth.config.AuthProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The ES256 key that signs access tokens. Loaded from PEM files (PKCS#8 private key, X.509 public key);
 * if none are configured, an ephemeral key is generated for local development. The key id is the JWK
 * thumbprint, so the same key always gets the same {@code kid}.
 */
@Component
public class SigningKeyProvider {

    private static final Logger log = LoggerFactory.getLogger(SigningKeyProvider.class);

    private final ECKey signingKey;
    private final JWKSet publicJwkSet;

    public SigningKeyProvider(AuthProperties properties) {
        AuthProperties.Jwt config = properties.jwt();
        boolean hasPrivate = config.privateKeyPath() != null && !config.privateKeyPath().isBlank();
        boolean hasPublic = config.publicKeyPath() != null && !config.publicKeyPath().isBlank();
        if (hasPrivate != hasPublic) {
            throw new IllegalStateException("Set both JWT_PRIVATE_KEY_PATH and JWT_PUBLIC_KEY_PATH, or neither.");
        }
        this.signingKey = hasPrivate
                ? load(Path.of(config.privateKeyPath()), Path.of(config.publicKeyPath()))
                : generate();
        this.publicJwkSet = new JWKSet(signingKey.toPublicJWK());
        log.info("JWT signing key loaded, kid={}", signingKey.getKeyID());
    }

    public ECKey signingKey() {
        return signingKey;
    }

    /** Public keys only; this is what the JWKS endpoint serves and what token verification uses. */
    public JWKSet publicJwkSet() {
        return publicJwkSet;
    }

    private static ECKey load(Path privatePem, Path publicPem) {
        try {
            KeyFactory factory = KeyFactory.getInstance("EC");
            ECPrivateKey privateKey = (ECPrivateKey) factory.generatePrivate(
                    new PKCS8EncodedKeySpec(readPem(privatePem)));
            ECPublicKey publicKey = (ECPublicKey) factory.generatePublic(
                    new X509EncodedKeySpec(readPem(publicPem)));
            if (!Curve.P_256.equals(Curve.forECParameterSpec(publicKey.getParams()))) {
                throw new IllegalStateException("JWT signing key must be on curve P-256 (ES256).");
            }
            return new ECKey.Builder(Curve.P_256, publicKey)
                    .privateKey(privateKey)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.ES256)
                    .keyIDFromThumbprint()
                    .build();
        } catch (IOException | GeneralSecurityException | JOSEException e) {
            throw new IllegalStateException("Cannot load JWT signing key from PEM files", e);
        }
    }

    private static ECKey generate() {
        log.warn("JWT_PRIVATE_KEY_PATH is not set; generated an ephemeral signing key. Tokens become invalid "
                + "on restart. Configure a key outside local development.");
        try {
            return new ECKeyGenerator(Curve.P_256)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.ES256)
                    .keyIDFromThumbprint(true)
                    .generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("Cannot generate JWT signing key", e);
        }
    }

    private static byte[] readPem(Path path) throws IOException {
        String pem = Files.readString(path, StandardCharsets.US_ASCII);
        String base64 = pem.replaceAll("-----(BEGIN|END) [A-Z ]+-----", "").replaceAll("\\s", "");
        return Base64.getDecoder().decode(base64);
    }
}
