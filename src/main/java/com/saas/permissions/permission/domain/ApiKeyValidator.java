package com.saas.permissions.permission.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Porta consultada pelo {@link ApiKeyValidationHandler}. Mantém o domain de
 * {@code permission} livre de qualquer conhecimento sobre como uma ApiKey é
 * armazenada ou validada em {@code billing} (regra de ouro em
 * docs/ARCHITECTURE.md: domain não conhece outro módulo) — quem faz essa
 * ponte é o adapter em {@code permission/infrastructure}.
 */
public interface ApiKeyValidator {

    /** The client that owns the key, or empty when the key is unknown or inactive. */
    Optional<UUID> findOwner(String apiKey);
}
