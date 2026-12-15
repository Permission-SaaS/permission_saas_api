package com.saas.permissions.identity.infrastructure.auth;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.saas.permissions.identity.domain.auth.RefreshToken;
import com.saas.permissions.identity.domain.auth.RefreshTokenRepository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class RefreshTokenRepositoryAdapter implements RefreshTokenRepository {

    private final JpaRefreshTokenRepository jpa;

    @Override
    public RefreshToken save(RefreshToken token) {
        return toDomain(jpa.save(toJpa(token)));
    }

    @Override
    public Optional<RefreshToken> findByTokenHash(String tokenHash) {
        return jpa.findByTokenHash(tokenHash).map(this::toDomain);
    }

    @Override
    @Transactional
    public boolean markUsed(UUID id, OffsetDateTime now) {
        return jpa.markUsed(id, now) == 1;
    }

    @Override
    @Transactional
    public void revokeFamily(UUID familyId, OffsetDateTime now) {
        jpa.revokeFamily(familyId, now);
    }

    private RefreshTokenJpaEntity toJpa(RefreshToken token) {
        return RefreshTokenJpaEntity.builder()
                .id(token.getId())
                .clientId(token.getClientId())
                .familyId(token.getFamilyId())
                .tokenHash(token.getTokenHash())
                .createdAt(token.getCreatedAt())
                .expiresAt(token.getExpiresAt())
                .usedAt(token.getUsedAt())
                .revokedAt(token.getRevokedAt())
                .build();
    }

    private RefreshToken toDomain(RefreshTokenJpaEntity entity) {
        return RefreshToken.builder()
                .id(entity.getId())
                .clientId(entity.getClientId())
                .familyId(entity.getFamilyId())
                .tokenHash(entity.getTokenHash())
                .createdAt(entity.getCreatedAt())
                .expiresAt(entity.getExpiresAt())
                .usedAt(entity.getUsedAt())
                .revokedAt(entity.getRevokedAt())
                .build();
    }
}
