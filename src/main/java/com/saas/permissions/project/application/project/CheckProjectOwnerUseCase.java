package com.saas.permissions.project.application.project;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.saas.permissions.project.domain.project.ProjectRepository;

import lombok.RequiredArgsConstructor;

/**
 * Tells whether a project that was not deleted belongs to the client. The api key path of {@code permission} asks it
 * before {@link CheckRouteAccessUseCase}, with the client that owns the key; the panel uses the
 * {@link FindProjectByIdUseCase} funnel instead, which throws.
 */
@Service
@RequiredArgsConstructor
public class CheckProjectOwnerUseCase {

    private final ProjectRepository projectRepository;

    public boolean execute(UUID clientId, UUID projectId) {
        return projectRepository.findByIdAndClientId(projectId, clientId)
                .filter(project -> project.getDeletedAt() == null)
                .isPresent();
    }
}
