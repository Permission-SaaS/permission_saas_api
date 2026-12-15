package com.saas.permissions.identity.infrastructure.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.saas.permissions.TestcontainersConfiguration;
import com.saas.permissions.identity.domain.auth.RefreshToken;
import com.saas.permissions.identity.domain.auth.RefreshTokenRepository;
import com.saas.permissions.identity.domain.auth.RefreshTokenSecret;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;

/** The two atomic updates of the refresh token table, on a real PostgreSQL. */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("RefreshTokenRepositoryAdapter (IT)")
class RefreshTokenRepositoryAdapterIT {

    // PostgreSQL keeps microseconds; truncating keeps the comparisons exact.
    private final OffsetDateTime now = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private ClientRepository clientRepository;

    private UUID clientId;

    @BeforeEach
    void createClient() {
        clientId = clientRepository.save(Client.builder()
                .name("Refresh token owner")
                .email("refresh-" + UUID.randomUUID() + "@email.com")
                .provider(AuthProvider.local)
                .build()).getId();
    }

    private RefreshToken saveToken(UUID familyId) {
        return refreshTokenRepository.save(
                RefreshToken.issue(clientId, familyId, RefreshTokenSecret.generate(), now, Duration.ofDays(7)));
    }

    @Test
    @DisplayName("should find a token by its hash")
    void shouldFindByHash() {
        RefreshToken saved = saveToken(UUID.randomUUID());

        assertThat(refreshTokenRepository.findByTokenHash(saved.getTokenHash()))
                .hasValueSatisfying(found -> {
                    assertThat(found.getId()).isEqualTo(saved.getId());
                    assertThat(found.getExpiresAt()).isEqualTo(now.plusDays(7));
                    assertThat(found.wasUsed()).isFalse();
                });
    }

    @Test
    @DisplayName("should mark a token as used only once")
    void shouldMarkUsedOnce() {
        RefreshToken saved = saveToken(UUID.randomUUID());

        assertThat(refreshTokenRepository.markUsed(saved.getId(), now)).isTrue();
        assertThat(refreshTokenRepository.markUsed(saved.getId(), now)).isFalse();
    }

    @Test
    @DisplayName("should not mark a revoked token as used")
    void shouldNotMarkRevoked() {
        RefreshToken saved = saveToken(UUID.randomUUID());
        refreshTokenRepository.revokeFamily(saved.getFamilyId(), now);

        assertThat(refreshTokenRepository.markUsed(saved.getId(), now)).isFalse();
    }

    @Test
    @DisplayName("should revoke every token of one family and no other")
    void shouldRevokeOneFamily() {
        UUID familyId = UUID.randomUUID();
        RefreshToken first = saveToken(familyId);
        RefreshToken second = saveToken(familyId);
        RefreshToken otherFamily = saveToken(UUID.randomUUID());

        refreshTokenRepository.revokeFamily(familyId, now);

        assertThat(refreshTokenRepository.findByTokenHash(first.getTokenHash()).orElseThrow().isRevoked()).isTrue();
        assertThat(refreshTokenRepository.findByTokenHash(second.getTokenHash()).orElseThrow().isRevoked()).isTrue();
        assertThat(refreshTokenRepository.findByTokenHash(otherFamily.getTokenHash()).orElseThrow().isRevoked())
                .isFalse();
    }
}
