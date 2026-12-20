package com.saas.permissions.permission.domain.dto;

import com.saas.permissions.permission.domain.DenialReason;

public record PermissionCheckResult(boolean granted, String reason) {

    public static PermissionCheckResult allow() {
        return new PermissionCheckResult(true, "granted");
    }

    public static PermissionCheckResult deny(DenialReason reason) {
        return new PermissionCheckResult(false, reason.text());
    }
}
