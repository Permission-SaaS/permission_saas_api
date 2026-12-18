package com.saas.permissions.identity.domain.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The login lock rules of the {@link Client}, with the "now" chosen by each test. */
@DisplayName("Client")
class ClientTest {

    private final OffsetDateTime now = OffsetDateTime.of(2026, 12, 18, 10, 0, 0, 0, ZoneOffset.UTC);

    private static Client client() {
        return Client.builder().name("Ana").email("ana@email.com").provider(AuthProvider.local).build();
    }

    private static void fail(Client client, int times, OffsetDateTime at) {
        for (int i = 0; i < times; i++) {
            client.recordFailedLogin(at);
        }
    }

    @Nested
    @DisplayName("lock after failed logins")
    class Lock {

        @Test
        @DisplayName("should stay unlocked after four failures")
        void shouldNotLockBeforeTheFifthFailure() {
            Client client = client();

            fail(client, 4, now);

            assertThat(client.getLoginAttempts()).isEqualTo(4);
            assertThat(client.isLocked(now)).isFalse();
        }

        @Test
        @DisplayName("should lock for 15 minutes on the fifth failure")
        void shouldLockOnTheFifthFailure() {
            Client client = client();

            fail(client, 5, now);

            assertThat(client.isBlocked()).isTrue();
            assertThat(client.getBlockExpiresAt()).isEqualTo(now.plusMinutes(15));
            assertThat(client.isLocked(now.plusMinutes(14))).isTrue();
        }

        @Test
        @DisplayName("should unlock by itself when the 15 minutes are over")
        void shouldUnlockWhenTheLockExpires() {
            Client client = client();
            fail(client, 5, now);

            assertThat(client.isLocked(now.plusMinutes(15))).isFalse();
        }

        @Test
        @DisplayName("should start the count over after an expired lock")
        void shouldRestartTheCountAfterAnExpiredLock() {
            Client client = client();
            fail(client, 5, now);

            client.recordFailedLogin(now.plusMinutes(16));

            assertThat(client.getLoginAttempts()).isEqualTo(1);
            assertThat(client.isBlocked()).isFalse();
            assertThat(client.getBlockExpiresAt()).isNull();
        }
    }

    @Nested
    @DisplayName("successful login")
    class Success {

        @Test
        @DisplayName("should clear the failures and record the access")
        void shouldClearTheFailures() {
            Client client = client();
            fail(client, 3, now);

            client.recordSuccessfulLogin(now.plusMinutes(1));

            assertThat(client.getLoginAttempts()).isZero();
            assertThat(client.isBlocked()).isFalse();
            assertThat(client.getLastLoginAt()).isEqualTo(now.plusMinutes(1));
        }
    }

    @Nested
    @DisplayName("who can sign in")
    class CanSignIn {

        @Test
        @DisplayName("should accept an active client")
        void shouldAcceptAnActiveClient() {
            assertThat(client().canSignIn()).isTrue();
        }

        @Test
        @DisplayName("should refuse an inactive or a deleted client")
        void shouldRefuseInactiveOrDeleted() {
            Client inactive = client();
            inactive.setStatus(ClientStatus.inactive);
            Client deleted = client();
            deleted.setDeletedAt(now);

            assertThat(inactive.canSignIn()).isFalse();
            assertThat(deleted.canSignIn()).isFalse();
        }
    }
}
