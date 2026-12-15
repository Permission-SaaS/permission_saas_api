-- Refresh tokens. The token itself is never stored, only its SHA-256 hash (64 hex characters);
-- the unique constraint is also the index the refresh uses to find it. Every token born from the
-- same login shares a family_id, so a reused token can revoke its whole family at once.
CREATE TABLE refresh_tokens (
    id            UUID         CONSTRAINT pk_refresh_tokens PRIMARY KEY DEFAULT gen_random_uuid(),

    client_id     UUID         NOT NULL,
    family_id     UUID         NOT NULL,
    token_hash    VARCHAR(64)  NOT NULL CONSTRAINT uq_refresh_tokens_token_hash UNIQUE,

    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at    TIMESTAMPTZ  NOT NULL,
    -- Set when the token is rotated: it was exchanged for a new one and must never come back.
    used_at       TIMESTAMPTZ,
    -- Set on logout or when reuse revokes the family.
    revoked_at    TIMESTAMPTZ,

    CONSTRAINT fk_refresh_tokens_client FOREIGN KEY (client_id) REFERENCES clients(id) ON DELETE CASCADE,

    CONSTRAINT refresh_tokens_expires_after_created CHECK (expires_at > created_at)
);

CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens(family_id);
CREATE INDEX idx_refresh_tokens_client_id ON refresh_tokens(client_id);
