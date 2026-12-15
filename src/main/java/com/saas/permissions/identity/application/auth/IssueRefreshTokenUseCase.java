package com.saas.permissions.identity.application.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.saas.permissions.identity.domain.auth.RefreshToken;
import com.saas.permissions.identity.domain.auth.RefreshTokenRepository;
import com.saas.permissions.identity.domain.auth.RefreshTokenSecret;

/** Starts a session: the first refresh token of a new family. The login calls it after checking the password. */
@Service
public class IssueRefreshTokenUseCase {

    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;
    private final Duration timeToLive;

    public IssueRefreshTokenUseCase(RefreshTokenRepository refreshTokenRepository, Clock clock,
            @Value("${app.jwt.refresh-token-ttl}") Duration timeToLive) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.clock = clock;
        this.timeToLive = timeToLive;
    }

    public IssuedRefreshToken execute(UUID clientId) {
        RefreshTokenSecret secret = RefreshTokenSecret.generate();
        RefreshToken token = RefreshToken.issue(clientId, UUID.randomUUID(), secret, OffsetDateTime.now(clock),
                timeToLive);
        refreshTokenRepository.save(token);
        return new IssuedRefreshToken(clientId, secret.value(), token.getExpiresAt());
    }
}
