package com.saas.permissions.project.api.project.mapper;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.saas.permissions.project.api.project.dto.CreateProjectRequest;
import com.saas.permissions.project.application.project.command.CreateProjectCommand;

@Component
public class CreateProjectMapper {

    public CreateProjectCommand map(UUID clientId, CreateProjectRequest request) {
        return new CreateProjectCommand(
                clientId,
                request.name(),
                request.description(),
                request.maxRoles());
    }
}
