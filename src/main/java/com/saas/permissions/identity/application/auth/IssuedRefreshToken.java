package com.saas.permissions.identity.application.auth;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A refresh token that was just issued: the value goes into the cookie, and {@code expiresAt} gives the cookie its
 * lifetime. Only here, right after it is born, is the value known; the database keeps only its hash.
 *
 * @param clientId  whose session it is, for the access token issued along with it
 * @param value     the token itself
 * @param expiresAt when it stops working
 */
public record IssuedRefreshToken(UUID clientId, String value, OffsetDateTime expiresAt) {

    /** Keeps the token out of logs and exception messages. */
    @Override
    public String toString() {
        return "IssuedRefreshToken[clientId=" + clientId + ", value=***, expiresAt=" + expiresAt + "]";
    }
}
