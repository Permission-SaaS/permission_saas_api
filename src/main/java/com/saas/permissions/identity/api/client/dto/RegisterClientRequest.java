package com.saas.permissions.identity.api.client.dto;

import com.saas.permissions.identity.domain.client.AuthProvider;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record RegisterClientRequest(

        @NotBlank String name,

        @NotBlank @Email String email,

        String phone,

        String rawPassword,

        AuthProvider provider,

        String providerId) {
}
