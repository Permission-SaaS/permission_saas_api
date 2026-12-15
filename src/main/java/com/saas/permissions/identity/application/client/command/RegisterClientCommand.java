package com.saas.permissions.identity.application.client.command;

import com.saas.permissions.identity.domain.client.AuthProvider;

public record RegisterClientCommand(
        String name,
        String email,
        String phone,
        String rawPassword,
        AuthProvider provider,
        String providerId) {
}
