package com.saas.permissions.identity.application.auth;

import org.springframework.stereotype.Service;

import com.saas.permissions.identity.application.auth.command.LoginCommand;

/**
 * {@code POST /auth/login}: checks the e-mail and password and starts a session.
 *
 * <p>
 * The contract the {@code AuthController} relies on:
 * <ul>
 * <li>returns the access token and the first refresh token of a new family;</li>
 * <li>a wrong e-mail or password throws a subclass of {@code AuthenticationFailedException} (401), with the same
 * message for both;</li>
 * <li>a locked account throws a subclass of {@code ResourceLockedException} (423).</li>
 * </ul>
 */
@Service
public class LoginUseCase {

    public AuthTokens execute(LoginCommand command) {
        // Block 3, part B1 (Jairo): the body is still to be written.
        throw new UnsupportedOperationException("Login is not implemented yet");
    }
}
