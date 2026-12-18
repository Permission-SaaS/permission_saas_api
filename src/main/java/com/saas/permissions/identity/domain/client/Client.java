package com.saas.permissions.identity.domain.client;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(of = "id")
public class Client {

    private UUID id;
    private String name;
    private String email;
    private String phone;
    private String passwordHash;
    private AuthProvider provider;
    private String providerId;

    @Builder.Default
    private ClientStatus status = ClientStatus.active;

    @Builder.Default
    private boolean emailVerified = false;

    @Builder.Default
    private boolean blocked = false;

    @Builder.Default
    private int loginAttempts = 0;

    private OffsetDateTime blockExpiresAt;
    private OffsetDateTime emailVerifiedAt;
    private OffsetDateTime lastLoginAt;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private OffsetDateTime deletedAt;

    /** Failed logins in a row that lock the account. */
    public static final int MAX_FAILED_LOGINS = 5;

    /** How long the lock lasts; after it, the account unlocks by itself. */
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    /** Whether the client may hold a session: active and not deleted. The login lock is a separate rule. */
    public boolean canSignIn() {
        return status == ClientStatus.active && deletedAt == null;
    }

    /** Locked by failed logins, and the lock has not expired yet. */
    public boolean isLocked(OffsetDateTime now) {
        return blocked && blockExpiresAt != null && now.isBefore(blockExpiresAt);
    }

    /**
     * Counts a wrong password. A lock that has already expired starts the count over; the fifth failure in a row locks
     * the account for {@link #LOCK_DURATION}.
     */
    public void recordFailedLogin(OffsetDateTime now) {
        if (blocked && !isLocked(now)) {
            unlock();
        }
        loginAttempts++;
        if (loginAttempts >= MAX_FAILED_LOGINS) {
            blocked = true;
            blockExpiresAt = now.plus(LOCK_DURATION);
        }
    }

    /** A right password: clears the failures and any expired lock, and records the access. */
    public void recordSuccessfulLogin(OffsetDateTime now) {
        unlock();
        lastLoginAt = now;
    }

    private void unlock() {
        loginAttempts = 0;
        blocked = false;
        blockExpiresAt = null;
    }

    /**
     * The form every e-mail is stored and looked up in: without surrounding spaces and in lower case, so
     * {@code Maria@x.com} and {@code maria@x.com} are the same account. The database enforces it with a unique index on
     * {@code lower(email)}.
     */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
