package com.saas.permissions.permission.domain;

import org.springframework.stereotype.Component;

import com.saas.permissions.permission.domain.dto.PermissionCheckRequest;
import com.saas.permissions.permission.domain.dto.PermissionCheckResult;

/**
 * Placeholder for a second authentication factor of the end user, such as a session token of the customer's own
 * system, on top of the api key. It always allows: no end user is modeled yet. The JWT of the panel is not this
 * factor: it identifies the client managing its projects, and {@code POST /validate-permission} does not take it.
 * The handler stays in the chain to show that a new link plugs in without changing
 * {@link ApiKeyValidationHandler} or {@link RoleRouteValidationHandler} (OCP).
 */
@Component
public class TokenValidationHandler extends PermissionValidationHandler {

    @Override
    protected PermissionCheckResult check(PermissionCheckRequest request) {
        return PermissionCheckResult.allow();
    }
}
