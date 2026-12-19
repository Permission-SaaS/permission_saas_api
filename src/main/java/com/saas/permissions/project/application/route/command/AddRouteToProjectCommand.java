package com.saas.permissions.project.application.route.command;

import java.util.UUID;

/**
 * @param clientId  the logged-in client, from the token; only its projects take a route
 * @param projectId the project that takes the route
 */
public record AddRouteToProjectCommand(
        UUID clientId,
        UUID projectId,
        String name,
        String path,
        String httpMethod,
        String description) {

}
