package com.saas.permissions.project.application.project;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.saas.permissions.project.domain.project.ProjectRepository;
import com.saas.permissions.project.domain.project.exception.ProjectNotFoundException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PurgeProjectUseCase {

    private final ProjectRepository projectRepository;

    public void execute(UUID clientId, UUID projectId) {
        // Not through FindProjectByIdUseCase: the purge also removes a project that was already soft deleted. The
        // owner check is the same query, so another client's project is still not found.
        if (projectRepository.findByIdAndClientId(projectId, clientId).isEmpty()) {
            throw new ProjectNotFoundException(projectId);
        }

        projectRepository.deleteById(projectId);
    }
}
