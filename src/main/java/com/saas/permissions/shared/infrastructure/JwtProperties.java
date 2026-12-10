package com.saas.permissions.shared.infrastructure;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The {@code app.jwt.*} properties. The secret signs and verifies the tokens with HS256 (the same secret on both ends),
 * so it needs at least 32 bytes: HS256 uses SHA-256, and a secret shorter than the hash's 256 bits is easier to
 * brute-force. Checking it here makes the application refuse to start with a clear message instead of the library's
 * error.
 *
 * @param secret          the HS256 secret, at least 32 bytes long
 * @param accessTokenTtl  how long an access token is valid
 * @param refreshTokenTtl how long a refresh token is valid
 */
@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {

    static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        Objects.requireNonNull(secret, "app.jwt.secret is required");
        Objects.requireNonNull(accessTokenTtl, "app.jwt.access-token-ttl is required");
        Objects.requireNonNull(refreshTokenTtl, "app.jwt.refresh-token-ttl is required");
        int secretBytes = secret.getBytes(StandardCharsets.UTF_8).length;
        if (secretBytes < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("app.jwt.secret needs at least " + MIN_SECRET_BYTES
                    + " bytes for HS256; it has " + secretBytes);
        }
    }
}
