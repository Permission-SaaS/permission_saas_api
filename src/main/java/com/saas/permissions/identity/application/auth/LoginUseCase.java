package com.saas.permissions.identity.application.auth;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.saas.permissions.identity.application.auth.command.LoginCommand;
import com.saas.permissions.identity.domain.auth.AccessTokenIssuer;
import com.saas.permissions.identity.domain.auth.exception.AccountLockedException;
import com.saas.permissions.identity.domain.auth.exception.InvalidCredentialsException;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;

/**
 * {@code POST /auth/login}: checks the e-mail and password and starts a session (a new family of refresh tokens).
 * A wrong password counts towards the lock ({@link Client#recordFailedLogin}); a locked account answers 423 without
 * looking at the password.
 */
@Service
public class LoginUseCase {

    private final ClientRepository clientRepository;
    private final PasswordEncoder passwordEncoder;
    private final IssueRefreshTokenUseCase issueRefreshTokenUseCase;
    private final AccessTokenIssuer accessTokenIssuer;
    private final Clock clock;

    /**
     * Compared against when the e-mail has no account, so an unknown e-mail takes as long as a wrong password and the
     * response time does not reveal which e-mails exist.
     */
    private final String unknownClientHash;

    public LoginUseCase(ClientRepository clientRepository, PasswordEncoder passwordEncoder,
            IssueRefreshTokenUseCase issueRefreshTokenUseCase, AccessTokenIssuer accessTokenIssuer, Clock clock) {
        this.clientRepository = clientRepository;
        this.passwordEncoder = passwordEncoder;
        this.issueRefreshTokenUseCase = issueRefreshTokenUseCase;
        this.accessTokenIssuer = accessTokenIssuer;
        this.clock = clock;
        this.unknownClientHash = passwordEncoder.encode("no-client-has-this-password");
    }

    /** The failed attempt must be saved even though a 401 follows it, hence {@code noRollbackFor}. */
    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public AuthTokens execute(LoginCommand command) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        Client client = clientRepository.findByEmail(Client.normalizeEmail(command.email())).orElse(null);

        if (client == null || !canUsePassword(client)) {
            passwordEncoder.matches(command.rawPassword(), unknownClientHash);
            throw new InvalidCredentialsException();
        }
        if (client.isLocked(now)) {
            throw new AccountLockedException();
        }
        if (!passwordEncoder.matches(command.rawPassword(), client.getPasswordHash())) {
            client.recordFailedLogin(now);
            clientRepository.save(client);
            throw new InvalidCredentialsException();
        }

        client.recordSuccessfulLogin(now);
        clientRepository.save(client);
        return new AuthTokens(accessTokenIssuer.issue(client.getId()),
                issueRefreshTokenUseCase.execute(client.getId()));
    }

    /** Only a local, active, not deleted account with a password signs in with one. */
    private static boolean canUsePassword(Client client) {
        return client.getProvider() == AuthProvider.local && client.getPasswordHash() != null && client.canSignIn();
    }
}
