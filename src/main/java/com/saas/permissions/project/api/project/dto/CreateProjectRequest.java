package com.saas.permissions.project.api.project.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** No {@code clientId}: the owner is the logged-in client, taken from the token. */
public record CreateProjectRequest(

        @NotBlank @Size(max = 120) String name,

        @Size(max = 500) String description,

        @NotNull @Min(1) Integer maxRoles) {

}
