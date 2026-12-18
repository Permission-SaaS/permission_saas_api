package com.saas.permissions.identity.domain.auth.exception;

import com.saas.permissions.shared.domain.exception.AuthenticationFailedException;

/**
 * One message for an unknown e-mail, a wrong password and an account that cannot sign in, so the response does not
 * tell a caller which e-mails have an account.
 */
public class InvalidCredentialsException extends AuthenticationFailedException {
    public InvalidCredentialsException() {
        super("Invalid e-mail or password");
    }
}
