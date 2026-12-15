package com.saas.permissions.identity.domain.auth.exception;

import com.saas.permissions.shared.domain.exception.AuthenticationFailedException;

/**
 * One message for every refused refresh (missing, unknown, expired, revoked or reused), so the response does not tell
 * a caller which tokens exist.
 */
public class InvalidRefreshTokenException extends AuthenticationFailedException {
    public InvalidRefreshTokenException() {
        super("Invalid or expired refresh token");
    }
}
