package com.saas.permissions.project.domain.route;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;

import com.saas.permissions.project.domain.route.exception.InvalidRouteDataException;
import com.saas.permissions.shared.domain.HttpMethod;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(of = "id")
public class Route {

    /** The sizes the {@code routes} table holds. */
    public static final int NAME_MAX_LENGTH = 80;
    public static final int PATH_MAX_LENGTH = 255;
    public static final int DESCRIPTION_MAX_LENGTH = 255;

    @Builder.Default
    private UUID id = UUID.randomUUID();

    private UUID projectId;

    private String name;
    private String path;
    private HttpMethod httpMethod;
    private String description;

    @Builder.Default
    private boolean isActive = true;

    @Builder.Default
    private OffsetDateTime createdAt = OffsetDateTime.now();
    private OffsetDateTime updatedAt;

    /**
     * A new route, with the rules every way of creating one shares (the API, the CSV import and the JSON import): the
     * name and the description trimmed, the method in any case, the path normalized ({@link #normalizePath}) and each
     * field within the size its column holds. A field that breaks a rule throws {@link InvalidRouteDataException}
     * naming it.
     */
    public static Route create(String name, String httpMethod, String path, String description) {
        String trimmedName = required("name", name);
        HttpMethod method = HttpMethod.parse(httpMethod)
                .orElseThrow(() -> new InvalidRouteDataException("httpMethod", HttpMethod.INVALID_MESSAGE));
        String normalizedPath = normalizePath(required("path", path));
        String trimmedDescription = description == null || description.isBlank() ? null : description.strip();

        ensureFits("name", trimmedName, NAME_MAX_LENGTH);
        ensureFits("path", normalizedPath, PATH_MAX_LENGTH);
        ensureFits("description", trimmedDescription, DESCRIPTION_MAX_LENGTH);

        return Route.builder()
                .name(trimmedName)
                .httpMethod(method)
                .path(normalizedPath)
                .description(trimmedDescription)
                .build();
    }

    /**
     * {@code orders/{id}/} becomes {@code /orders/{id}}: spaces trimmed, one slash at the start and none at the end.
     * Without it, {@code /orders/} and {@code orders} would be two routes, and a grant on one would not count for the
     * other.
     */
    public static String normalizePath(String path) {
        String normalized = path.strip();

        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }

        while (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        return normalized;
    }

    /**
     * What makes a route unique in its project: the method and the normalized path, ignoring case, as the unique index
     * {@code uq_routes_project_method_path} does. Two routes with the same key are the same route.
     */
    public String key() {
        return key(this.httpMethod, this.path);
    }

    /** Whether this is the route {@code method} and {@code path} point to, under the rule of {@link #key()}. */
    public boolean matches(HttpMethod method, String path) {
        return method != null && path != null && key().equals(key(method, path));
    }

    private static String key(HttpMethod method, String path) {
        return method + " " + normalizePath(path).toLowerCase(Locale.ROOT);
    }

    private static String required(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidRouteDataException(field, "must not be blank");
        }

        return value.strip();
    }

    private static void ensureFits(String field, String value, int maxLength) {
        if (value != null && value.length() > maxLength) {
            throw new InvalidRouteDataException(field, "must have at most " + maxLength + " characters");
        }
    }

    @Override
    public String toString() {
        return "Route{" +
                "id=" + id +
                ", projectId=" + projectId +
                ", name='" + name + '\'' +
                ", httpMethod='" + httpMethod + '\'' +
                ", path='" + path + '\'' +
                ", description='" + description + '\'' +
                ", isActive=" + isActive +
                ", createdAt=" + createdAt +
                ", updatedAt=" + updatedAt +
                '}';
    }
}
