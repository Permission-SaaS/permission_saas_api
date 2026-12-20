package com.saas.permissions.project.api.route.dto;

import com.saas.permissions.shared.domain.HttpMethod;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AddRouteRequest(

        @NotBlank @Size(max = 80) String name,

        @NotBlank @Pattern(regexp = "^/.*", message = "must start with '/'") @Size(max = 255) String path,

        @NotBlank @Pattern(regexp = HttpMethod.PATTERN, message = HttpMethod.INVALID_MESSAGE) String httpMethod,

        @Size(max = 255) String description) {

}
