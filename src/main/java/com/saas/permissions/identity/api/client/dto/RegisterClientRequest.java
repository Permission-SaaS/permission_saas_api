package com.saas.permissions.identity.api.client.dto;

import com.saas.permissions.identity.domain.client.AuthProvider;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterClientRequest(

        @NotBlank String name,

        @NotBlank @Email String email,

        String phone,

        // BCrypt only reads the first 72 bytes, and Spring Security refuses a longer password.
        @NotBlank @Size(min = 8, max = 72) String rawPassword,

        AuthProvider provider,

        String providerId) {
}
