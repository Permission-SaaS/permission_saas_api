package com.saas.permissions.shared.domain.exception;

/**
 * The caller could not be authenticated by a use case: a refresh token that is unknown, expired, revoked or reused,
 * or (in the login) a wrong e-mail or password. Answers 401. A missing or invalid access token never gets here: the
 * security filters answer it before any controller runs.
 */
public abstract class AuthenticationFailedException extends DomainException {
    protected AuthenticationFailedException(String message) {
        super(message);
    }
}
