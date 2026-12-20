package com.saas.permissions.permission.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.saas.permissions.permission.domain.dto.DenialReason;
import com.saas.permissions.permission.domain.dto.PermissionCheckRequest;
import com.saas.permissions.permission.domain.dto.PermissionCheckResult;

import lombok.RequiredArgsConstructor;

/**
 * First link of the chain: the api key must be active and belong to the owner of the project asked about. Both
 * checks live here, not in a separate handler, because the handlers are singletons with no state between links: a
 * later handler would have to look the key up again, and that lookup is the slowest step of the chain.
 */
@Component
@RequiredArgsConstructor
public class ApiKeyValidationHandler extends PermissionValidationHandler {

    private final ApiKeyValidator apiKeyValidator;
    private final ProjectOwnership projectOwnership;

    @Override
    protected PermissionCheckResult check(PermissionCheckRequest request) {
        Optional<UUID> owner = apiKeyValidator.findOwner(request.apiKey());

        if (owner.isEmpty()) {
            return PermissionCheckResult.deny(DenialReason.INVALID_API_KEY);
        }

        // Another client's project is denied like a missing one: a reason of its own would confirm it exists.
        if (!projectOwnership.isOwnedBy(request.projectId(), owner.get())) {
            return PermissionCheckResult.deny(DenialReason.PROJECT_NOT_FOUND);
        }

        return PermissionCheckResult.allow();
    }
}
