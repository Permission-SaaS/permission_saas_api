package com.saas.permissions.project.application.role.command;

import java.util.UUID;

/**
 * @param clientId  the logged-in client, from the token; only its projects take a role
 * @param projectId the project that takes the role
 */
public record AddRoleToProjectCommand(
        UUID clientId,
        UUID projectId,
        String name,
        String description) {

}
