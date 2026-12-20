package com.saas.permissions.permission.domain;

import java.util.UUID;

/**
 * Port asked by the {@link ApiKeyValidationHandler} whether a project belongs to the client that owns the api key.
 * The adapter in {@code permission/infrastructure} answers it through a use case of {@code project}.
 */
public interface ProjectOwnership {

    /** True when the project exists, was not deleted and belongs to the client. */
    boolean isOwnedBy(UUID projectId, UUID clientId);
}
