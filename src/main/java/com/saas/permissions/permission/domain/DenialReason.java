package com.saas.permissions.permission.domain;

/**
 * Why a permission check was denied, in the order the chain checks. A closed list on purpose:
 * {@link com.saas.permissions.permission.domain.dto.PermissionCheckResult#deny} takes only one of these, so no handler can deny with a text of its own. The
 * {@link #text()} is part of the public contract of {@code POST /validate-permission} (docs/API.md), so the
 * integration test compares the literal text: changing one here must break it.
 */
public enum DenialReason {

    INVALID_API_KEY("invalid or inactive api key"),

    /**
     * Given by two handlers: {@link ApiKeyValidationHandler} for another client's project and
     * {@link RoleRouteValidationHandler} for a missing or inactive one. One text for both, so the answer never
     * confirms that another client's project exists.
     */
    PROJECT_NOT_FOUND("project not found or inactive"),

    ROUTE_NOT_FOUND("route not registered in the project"),
    ROUTE_INACTIVE("route is inactive"),
    ROLE_NOT_FOUND("role not registered in the project"),
    ROLE_INACTIVE("role is inactive"),
    ROLE_HAS_NO_GRANT("role has no active grant on this route");

    private final String text;

    DenialReason(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
