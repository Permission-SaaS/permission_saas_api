package com.saas.permissions.project.api.project.dto;

import java.time.OffsetDateTime;
import java.util.List;

import com.saas.permissions.shared.domain.HttpMethod;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A project as a JSON file: what {@code GET /projects/{id}/export} writes and {@code POST /projects/import} reads back.
 *
 * <p>
 * It carries no ids and no owner. The import always creates a new project, for the client of the token, so a file
 * cannot point at anything that already exists. A role's grants name their routes by method and path, which are unique
 * in a project. The sizes are the columns' and, with the list limits, keep one file from holding an unbounded amount
 * of data even under the byte limit of the import.
 */
public record ProjectFile(

        @NotNull @Pattern(regexp = FORMAT, message = "must be '" + FORMAT + "'") String format,

        @NotNull @Min(VERSION) @Max(VERSION) Integer version,

        /** When the file was written. Informative only: the import ignores it. */
        OffsetDateTime exportedAt,

        @NotBlank @Size(max = 120) String name,

        @Size(max = 500) String description,

        @NotNull @Min(1) Integer maxRoles,

        @NotNull @Size(max = MAX_ROUTES) List<@NotNull @Valid RouteEntry> routes,

        @NotNull @Size(max = MAX_ROLES) List<@NotNull @Valid RoleEntry> roles) {

    /** Tells a project file apart from any other JSON. */
    public static final String FORMAT = "permission-saas/project";

    /** Raised when the format changes in a way an older import cannot read. */
    public static final int VERSION = 1;

    public static final int MAX_ROUTES = 500;
    public static final int MAX_ROLES = 100;

    public record RouteEntry(

            @NotBlank @Size(max = 80) String name,

            @NotBlank @Pattern(regexp = HttpMethod.PATTERN, message = HttpMethod.INVALID_MESSAGE) String httpMethod,

            @NotBlank @Size(max = 255) String path,

            @Size(max = 255) String description) {
    }

    public record RoleEntry(

            @NotBlank @Size(max = 80) String name,

            @Size(max = 255) String description,

            /** The routes the role may call: only the active grants, since a revoked one is history. */
            @NotNull @Size(max = MAX_ROUTES) List<@NotNull @Valid GrantEntry> grants) {
    }

    /** A route a role may call, named by its method and path. */
    public record GrantEntry(

            @NotBlank @Pattern(regexp = HttpMethod.PATTERN, message = HttpMethod.INVALID_MESSAGE) String httpMethod,

            @NotBlank @Size(max = 255) String path) {
    }
}
