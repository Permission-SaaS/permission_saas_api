package com.saas.permissions.project.application.project;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.saas.permissions.project.domain.project.Project;
import com.saas.permissions.project.domain.project.ProjectRepository;
import com.saas.permissions.project.domain.project.exception.ProjectNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * Loads a project of the logged-in client that was not deleted. Every use case that reads or changes one project
 * starts here, so the owner rule lives in one place. Another client's project fails exactly like one that does not
 * exist: the caller cannot even learn that the id is taken.
 */
@Service
@RequiredArgsConstructor
public class FindProjectByIdUseCase {

    private final ProjectRepository projectRepository;

    public Project execute(UUID clientId, UUID projectId) {
        return projectRepository.findByIdAndClientId(projectId, clientId)
                .filter(project -> project.getDeletedAt() == null)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
    }
}
