package com.saas.permissions.identity.domain.auth;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository {

    RefreshToken save(RefreshToken token);

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Marks the token as used only if it is still unused and not revoked, in one atomic step. Returns {@code false} when
     * another request got there first: two refreshes with the same token at the same time count as reuse.
     */
    boolean markUsed(UUID id, OffsetDateTime now);

    /** Revokes every token of the family that is not revoked yet. */
    void revokeFamily(UUID familyId, OffsetDateTime now);
}
