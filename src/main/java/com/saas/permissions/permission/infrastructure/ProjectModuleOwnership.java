package com.saas.permissions.permission.infrastructure;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.saas.permissions.permission.domain.ProjectOwnership;
import com.saas.permissions.project.application.project.CheckProjectOwnerUseCase;

import lombok.RequiredArgsConstructor;

/** Implements the {@link ProjectOwnership} port through the {@code project} use case. */
@Component
@RequiredArgsConstructor
public class ProjectModuleOwnership implements ProjectOwnership {

    private final CheckProjectOwnerUseCase checkProjectOwnerUseCase;

    @Override
    public boolean isOwnedBy(UUID projectId, UUID clientId) {
        return checkProjectOwnerUseCase.execute(clientId, projectId);
    }
}
