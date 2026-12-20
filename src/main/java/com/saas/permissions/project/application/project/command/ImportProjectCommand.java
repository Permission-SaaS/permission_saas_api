package com.saas.permissions.project.application.project.command;

import java.util.List;
import java.util.UUID;

/** A project read from a file, for {@code clientId}: the client of the token, never one named in the file. */
public record ImportProjectCommand(
        UUID clientId,
        String name,
        String description,
        Integer maxRoles,
        List<RouteData> routes,
        List<RoleData> roles) {

    public record RouteData(String name, String httpMethod, String path, String description) {
    }

    public record RoleData(String name, String description, List<GrantData> grants) {
    }

    /** A route the role may call, by method and path. */
    public record GrantData(String httpMethod, String path) {
    }
}
