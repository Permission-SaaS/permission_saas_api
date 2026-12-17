package com.saas.permissions.identity.application.auth;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.saas.permissions.identity.domain.auth.AccessTokenIssuer;
import com.saas.permissions.identity.domain.auth.exception.InvalidRefreshTokenException;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import com.saas.permissions.identity.domain.client.ClientStatus;

import lombok.RequiredArgsConstructor;

/**
 * {@code POST /auth/refresh}: the rotation of the refresh token plus a new access token. A client deactivated or
 * deleted after the login loses the session here, instead of renewing it for as long as the refresh token lasts.
 */
@Service
@RequiredArgsConstructor
public class RefreshSessionUseCase {

    private final RotateRefreshTokenUseCase rotateRefreshTokenUseCase;
    private final RevokeRefreshTokenUseCase revokeRefreshTokenUseCase;
    private final ClientRepository clientRepository;
    private final AccessTokenIssuer accessTokenIssuer;

    /** The rotation joins this transaction; as in it, a revocation must survive the 401 that follows. */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthTokens execute(String rawRefreshToken) {
        IssuedRefreshToken refreshToken = rotateRefreshTokenUseCase.execute(rawRefreshToken);

        boolean canKeepSession = clientRepository.findById(refreshToken.clientId())
                .map(RefreshSessionUseCase::canKeepSession)
                .orElse(false);
        if (!canKeepSession) {
            revokeRefreshTokenUseCase.execute(refreshToken.value());
            throw new InvalidRefreshTokenException();
        }

        return new AuthTokens(accessTokenIssuer.issue(refreshToken.clientId()), refreshToken);
    }

    /**
     * Active and not deleted. The lock after failed logins is left out on purpose: it protects the password, and if it
     * also ended sessions, anyone could log a client out by typing wrong passwords for their e-mail.
     */
    private static boolean canKeepSession(Client client) {
        return client.getStatus() == ClientStatus.active && client.getDeletedAt() == null;
    }
}
