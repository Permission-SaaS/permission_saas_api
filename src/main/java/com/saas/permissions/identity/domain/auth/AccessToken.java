package com.saas.permissions.identity.domain.auth;

import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * An access token: a signed JWT the client sends as {@code Authorization: Bearer} on every request. It is not stored
 * anywhere and cannot be revoked; it simply stops working at {@code expiresAt}.
 *
 * @param value     the encoded JWT
 * @param issuedAt  its {@code iat} claim
 * @param expiresAt its {@code exp} claim
 */
public record AccessToken(String value, OffsetDateTime issuedAt, OffsetDateTime expiresAt) {

    /** How long it is valid, counted from when it was issued: the {@code expiresIn} of the login response. */
    public Duration lifetime() {
        return Duration.between(issuedAt, expiresAt);
    }

    /** Keeps the token out of logs and exception messages. */
    @Override
    public String toString() {
        return "AccessToken[value=***, issuedAt=" + issuedAt + ", expiresAt=" + expiresAt + "]";
    }
}
