package com.saas.permissions.identity.application.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.saas.permissions.identity.domain.auth.RefreshToken;
import com.saas.permissions.identity.domain.auth.RefreshTokenRepository;
import com.saas.permissions.identity.domain.auth.RefreshTokenSecret;
import com.saas.permissions.identity.domain.auth.exception.InvalidRefreshTokenException;

@DisplayName("Refresh token use cases over a fake repository")
class RefreshTokenUseCasesTest {

    private static final Duration TIME_TO_LIVE = Duration.ofDays(7);

    /** A clock the test moves forward by hand. */
    private static class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-12-11T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }
    }

    private static class FakeRefreshTokenRepository implements RefreshTokenRepository {

        private final Map<UUID, RefreshToken> tokens = new LinkedHashMap<>();

        @Override
        public RefreshToken save(RefreshToken token) {
            UUID id = token.getId() != null ? token.getId() : UUID.randomUUID();
            RefreshToken saved = copy(token, id, token.getUsedAt(), token.getRevokedAt());
            tokens.put(id, saved);
            return saved;
        }

        @Override
        public Optional<RefreshToken> findByTokenHash(String tokenHash) {
            return tokens.values().stream().filter(token -> token.getTokenHash().equals(tokenHash)).findFirst();
        }

        @Override
        public boolean markUsed(UUID id, OffsetDateTime now) {
            RefreshToken token = tokens.get(id);
            if (token == null || token.wasUsed() || token.isRevoked()) {
                return false;
            }
            tokens.put(id, copy(token, id, now, null));
            return true;
        }

        @Override
        public void revokeFamily(UUID familyId, OffsetDateTime now) {
            tokens.replaceAll((id, token) -> token.getFamilyId().equals(familyId) && !token.isRevoked()
                    ? copy(token, id, token.getUsedAt(), now)
                    : token);
        }

        RefreshToken byValue(String value) {
            return findByTokenHash(new RefreshTokenSecret(value).hash()).orElseThrow();
        }

        private static RefreshToken copy(RefreshToken token, UUID id, OffsetDateTime usedAt,
                OffsetDateTime revokedAt) {
            return new RefreshToken(id, token.getClientId(), token.getFamilyId(), token.getTokenHash(),
                    token.getCreatedAt(), token.getExpiresAt(), usedAt, revokedAt);
        }
    }

    private final UUID clientId = UUID.randomUUID();
    private MutableClock clock;
    private FakeRefreshTokenRepository repository;
    private IssueRefreshTokenUseCase issue;
    private RotateRefreshTokenUseCase rotate;
    private RevokeRefreshTokenUseCase revoke;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        repository = new FakeRefreshTokenRepository();
        issue = new IssueRefreshTokenUseCase(repository, clock, TIME_TO_LIVE);
        rotate = new RotateRefreshTokenUseCase(repository, clock, TIME_TO_LIVE);
        revoke = new RevokeRefreshTokenUseCase(repository, clock);
    }

    @Nested
    @DisplayName("issue")
    class Issue {

        @Test
        @DisplayName("should store only the hash of the token, valid for the time to live")
        void shouldStoreOnlyTheHash() {
            IssuedRefreshToken issued = issue.execute(clientId);

            RefreshToken stored = repository.byValue(issued.value());
            assertThat(stored.getTokenHash()).isNotEqualTo(issued.value()).hasSize(64);
            assertThat(stored.getClientId()).isEqualTo(clientId);
            assertThat(issued.expiresAt()).isEqualTo(OffsetDateTime.now(clock).plus(TIME_TO_LIVE));
        }

        @Test
        @DisplayName("should start a new family on every login")
        void shouldStartNewFamily() {
            IssuedRefreshToken first = issue.execute(clientId);
            IssuedRefreshToken second = issue.execute(clientId);

            assertThat(repository.byValue(first.value()).getFamilyId())
                    .isNotEqualTo(repository.byValue(second.value()).getFamilyId());
        }
    }

    @Nested
    @DisplayName("rotate")
    class Rotate {

        @Test
        @DisplayName("should exchange the token for a new one of the same family and mark the old one as used")
        void shouldRotate() {
            IssuedRefreshToken first = issue.execute(clientId);

            IssuedRefreshToken second = rotate.execute(first.value());

            assertThat(second.value()).isNotEqualTo(first.value());
            assertThat(second.clientId()).isEqualTo(clientId);
            assertThat(repository.byValue(second.value()).getFamilyId())
                    .isEqualTo(repository.byValue(first.value()).getFamilyId());
            assertThat(repository.byValue(first.value()).wasUsed()).isTrue();
        }

        @Test
        @DisplayName("should revoke the whole family when a used token comes back")
        void shouldRevokeFamilyOnReuse() {
            IssuedRefreshToken first = issue.execute(clientId);
            IssuedRefreshToken second = rotate.execute(first.value());

            assertThatThrownBy(() -> rotate.execute(first.value())).isInstanceOf(InvalidRefreshTokenException.class);

            assertThat(repository.byValue(second.value()).isRevoked()).isTrue();
            assertThatThrownBy(() -> rotate.execute(second.value()))
                    .isInstanceOf(InvalidRefreshTokenException.class);
        }

        @Test
        @DisplayName("should leave other families alone when it revokes one")
        void shouldKeepOtherFamilies() {
            IssuedRefreshToken otherSession = issue.execute(clientId);
            IssuedRefreshToken first = issue.execute(clientId);
            rotate.execute(first.value());

            assertThatThrownBy(() -> rotate.execute(first.value())).isInstanceOf(InvalidRefreshTokenException.class);

            assertThat(rotate.execute(otherSession.value()).clientId()).isEqualTo(clientId);
        }

        @Test
        @DisplayName("should treat losing a race for the same token as reuse")
        void shouldTreatLostRaceAsReuse() {
            FakeRefreshTokenRepository racing = new FakeRefreshTokenRepository() {
                @Override
                public boolean markUsed(UUID id, OffsetDateTime now) {
                    return false;
                }
            };
            IssuedRefreshToken first = new IssueRefreshTokenUseCase(racing, clock, TIME_TO_LIVE).execute(clientId);
            RotateRefreshTokenUseCase rotateRacing = new RotateRefreshTokenUseCase(racing, clock, TIME_TO_LIVE);

            assertThatThrownBy(() -> rotateRacing.execute(first.value()))
                    .isInstanceOf(InvalidRefreshTokenException.class);
            assertThat(racing.byValue(first.value()).isRevoked()).isTrue();
        }

        @Test
        @DisplayName("should refuse an expired token without marking it as used")
        void shouldRefuseExpired() {
            IssuedRefreshToken first = issue.execute(clientId);
            clock.advance(TIME_TO_LIVE);

            assertThatThrownBy(() -> rotate.execute(first.value())).isInstanceOf(InvalidRefreshTokenException.class);
            assertThat(repository.byValue(first.value()).wasUsed()).isFalse();
        }

        @Test
        @DisplayName("should accept a token one second before it expires")
        void shouldAcceptJustBeforeExpiry() {
            IssuedRefreshToken first = issue.execute(clientId);
            clock.advance(TIME_TO_LIVE.minusSeconds(1));

            assertThat(rotate.execute(first.value()).clientId()).isEqualTo(clientId);
        }

        @Test
        @DisplayName("should refuse an unknown, empty or missing token")
        void shouldRefuseUnknown() {
            assertThatThrownBy(() -> rotate.execute("not-a-token")).isInstanceOf(InvalidRefreshTokenException.class);
            assertThatThrownBy(() -> rotate.execute(" ")).isInstanceOf(InvalidRefreshTokenException.class);
            assertThatThrownBy(() -> rotate.execute(null)).isInstanceOf(InvalidRefreshTokenException.class);
        }
    }

    @Nested
    @DisplayName("revoke (logout)")
    class Revoke {

        @Test
        @DisplayName("should make the token and the rest of its family useless")
        void shouldRevokeSession() {
            IssuedRefreshToken first = issue.execute(clientId);
            IssuedRefreshToken second = rotate.execute(first.value());

            revoke.execute(second.value());

            assertThatThrownBy(() -> rotate.execute(second.value()))
                    .isInstanceOf(InvalidRefreshTokenException.class);
        }

        @Test
        @DisplayName("should do nothing for an unknown, empty or missing token")
        void shouldIgnoreUnknown() {
            assertThatNoException().isThrownBy(() -> {
                revoke.execute("not-a-token");
                revoke.execute(" ");
                revoke.execute(null);
            });
        }
    }
}
