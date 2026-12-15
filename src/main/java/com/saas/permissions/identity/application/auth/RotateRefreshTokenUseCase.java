package com.saas.permissions.identity.application.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.saas.permissions.identity.domain.auth.RefreshToken;
import com.saas.permissions.identity.domain.auth.RefreshTokenRepository;
import com.saas.permissions.identity.domain.auth.RefreshTokenSecret;
import com.saas.permissions.identity.domain.auth.exception.InvalidRefreshTokenException;

import lombok.extern.slf4j.Slf4j;

/**
 * The refresh: exchanges a refresh token for a new one of the same family. The old one is marked as used and never
 * works again; if it does come back, the whole family is revoked.
 */
@Slf4j
@Service
public class RotateRefreshTokenUseCase {

    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;
    private final Duration timeToLive;

    public RotateRefreshTokenUseCase(RefreshTokenRepository refreshTokenRepository, Clock clock,
            @Value("${app.jwt.refresh-token-ttl}") Duration timeToLive) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.clock = clock;
        this.timeToLive = timeToLive;
    }

    /**
     * Marking the old token and saving the new one commit together. The revocation on reuse must survive the 401 that
     * follows it, hence {@code noRollbackFor}: by default an exception would roll it back.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public IssuedRefreshToken execute(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        RefreshToken current = refreshTokenRepository.findByTokenHash(new RefreshTokenSecret(rawToken).hash())
                .orElseThrow(InvalidRefreshTokenException::new);

        if (current.wasUsed()) {
            throw reuseDetected(current, now);
        }
        if (current.isRevoked() || current.isExpired(now)) {
            throw new InvalidRefreshTokenException();
        }
        if (!refreshTokenRepository.markUsed(current.getId(), now)) {
            // Another request used this token between the lookup and now.
            throw reuseDetected(current, now);
        }

        RefreshTokenSecret secret = RefreshTokenSecret.generate();
        RefreshToken next = RefreshToken.issue(current.getClientId(), current.getFamilyId(), secret, now, timeToLive);
        refreshTokenRepository.save(next);
        return new IssuedRefreshToken(current.getClientId(), secret.value(), next.getExpiresAt());
    }

    private InvalidRefreshTokenException reuseDetected(RefreshToken token, OffsetDateTime now) {
        refreshTokenRepository.revokeFamily(token.getFamilyId(), now);
        log.warn("Refresh token reuse detected: revoked family {} of client {}", token.getFamilyId(),
                token.getClientId());
        return new InvalidRefreshTokenException();
    }
}
