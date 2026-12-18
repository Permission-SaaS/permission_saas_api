package com.saas.permissions.project.application.project.query;

import java.util.UUID;

/**
 * The filters of the project list. A null {@code name} or {@code onlyActive} means "do not filter by it"; the
 * {@code clientId} comes from the token and is never null, because the list only ever shows the client's own projects.
 */
public record SearchProjectsQuery(
        UUID clientId,
        String name,
        Boolean onlyActive) {

}
