package com.saas.permissions.identity.application.auth;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.saas.permissions.identity.domain.auth.RefreshTokenRepository;
import com.saas.permissions.identity.domain.auth.RefreshTokenSecret;

import lombok.RequiredArgsConstructor;

/**
 * The logout: revokes the session the refresh token belongs to, that is, its whole family. A missing or unknown token
 * is not an error: the session is already gone, and the logout ends the same way.
 */
@Service
@RequiredArgsConstructor
public class RevokeRefreshTokenUseCase {

    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;

    @Transactional
    public void execute(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }

        refreshTokenRepository.findByTokenHash(new RefreshTokenSecret(rawToken).hash())
                .ifPresent(token -> refreshTokenRepository.revokeFamily(token.getFamilyId(),
                        OffsetDateTime.now(clock)));
    }
}
