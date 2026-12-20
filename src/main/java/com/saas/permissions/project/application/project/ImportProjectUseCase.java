package com.saas.permissions.project.application.project;

import org.springframework.stereotype.Service;

import com.saas.permissions.project.application.project.command.ImportProjectCommand;
import com.saas.permissions.project.application.project.command.ImportProjectCommand.GrantData;
import com.saas.permissions.project.application.project.command.ImportProjectCommand.RoleData;
import com.saas.permissions.project.domain.project.Project;
import com.saas.permissions.project.domain.project.ProjectRepository;
import com.saas.permissions.project.domain.project.exception.InvalidProjectFileException;
import com.saas.permissions.project.domain.role.Role;
import com.saas.permissions.project.domain.route.Route;
import com.saas.permissions.shared.domain.HttpMethod;
import com.saas.permissions.shared.domain.exception.BusinessRuleException;

import lombok.RequiredArgsConstructor;

/**
 * Creates a project from a file written by the export, always as a new project of the logged-in client: the file has
 * no ids and no owner, so nothing that already exists changes.
 *
 * <p>
 * The project is built through the aggregate's own methods ({@code addRoute}, {@code addRole},
 * {@code grantRouteToRole}), so a file goes through the same rules as the screens: routes normalized and unique, roles
 * unique and within {@code maxRoles}. A file that breaks one is refused whole, before anything is saved.
 */
@Service
@RequiredArgsConstructor
public class ImportProjectUseCase {

    private final ProjectRepository projectRepository;

    public Project execute(ImportProjectCommand command) {
        return projectRepository.save(build(command));
    }

    private Project build(ImportProjectCommand command) {
        Project project = Project.builder()
                .clientId(command.clientId())
                .name(command.name())
                .description(command.description())
                .maxRoles(command.maxRoles())
                .build();

        try {
            command.routes().forEach(route -> project.addRoute(
                    Route.create(route.name(), route.httpMethod(), route.path(), route.description())));

            command.roles().forEach(role -> addRole(project, role));
        } catch (BusinessRuleException ex) {
            // A repeated route, role or grant, or more roles than maxRoles. On the screens it is a conflict with what
            // the project already has; here the project is new, so it is the file that is wrong.
            throw new InvalidProjectFileException(ex.getMessage());
        }

        return project;
    }

    private void addRole(Project project, RoleData data) {
        Role role = Role.builder()
                .name(data.name())
                .description(data.description())
                .build();

        project.addRole(role);

        for (GrantData grant : data.grants()) {
            Route route = HttpMethod.parse(grant.httpMethod())
                    .flatMap(method -> project.findRoute(method, grant.path()))
                    .orElseThrow(() -> new InvalidProjectFileException("role '" + data.name() + "' grants "
                            + grant.httpMethod() + " " + grant.path() + ", which is not one of the file's routes"));

            project.grantRouteToRole(role.getId(), route.getId());
        }
    }
}
