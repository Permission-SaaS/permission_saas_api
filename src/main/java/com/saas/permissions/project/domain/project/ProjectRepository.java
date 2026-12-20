package com.saas.permissions.project.domain.project;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository {

    Project save(Project project);

    /**
     * Any client's project. Only {@code CheckRouteAccessUseCase} uses it, in the permission check, which comes in with
     * an {@code ApiKey} whose owner was already checked against the project; the panel goes through
     * {@link #findByIdAndClientId}.
     */
    Optional<Project> findById(UUID id);

    /**
     * The project only if this client owns it, deleted or not; another client's project is not found. It is the
     * owner rule's funnel: the panel loads a project only through here.
     */
    Optional<Project> findByIdAndClientId(UUID id, UUID clientId);

    /** The client's projects that were not deleted, whose name contains {@code name}, ignoring case. */
    List<Project> searchByName(UUID clientId, String name);

    void deleteById(UUID id);
}
