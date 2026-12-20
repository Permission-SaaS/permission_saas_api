package com.saas.permissions.project.api.project.mapper;

import java.text.Normalizer;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.saas.permissions.project.api.project.dto.ProjectFile;
import com.saas.permissions.project.api.project.dto.ProjectFile.GrantEntry;
import com.saas.permissions.project.api.project.dto.ProjectFile.RoleEntry;
import com.saas.permissions.project.api.project.dto.ProjectFile.RouteEntry;
import com.saas.permissions.project.application.project.command.ImportProjectCommand;
import com.saas.permissions.project.application.project.command.ImportProjectCommand.GrantData;
import com.saas.permissions.project.application.project.command.ImportProjectCommand.RoleData;
import com.saas.permissions.project.application.project.command.ImportProjectCommand.RouteData;
import com.saas.permissions.project.domain.project.Project;
import com.saas.permissions.project.domain.role.Role;
import com.saas.permissions.project.domain.route.Route;

import lombok.RequiredArgsConstructor;

/** Turns a project into its file, for the export, and a file into the import command. */
@Component
@RequiredArgsConstructor
public class ProjectFileMapper {

    /** The same order on every export, so two exports of an unchanged project are the same file. */
    private static final Comparator<Route> BY_PATH_THEN_METHOD = Comparator
            .comparing(Route::getPath, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Route::getHttpMethod);

    private final Clock clock;

    public ProjectFile toFile(Project project) {
        List<RouteEntry> routes = project.getRoutes().stream()
                .sorted(BY_PATH_THEN_METHOD)
                .map(route -> new RouteEntry(route.getName(), route.getHttpMethod().name(), route.getPath(),
                        route.getDescription()))
                .toList();

        List<RoleEntry> roles = project.getRoles().stream()
                .sorted(Comparator.comparing(Role::getName, String.CASE_INSENSITIVE_ORDER))
                .map(role -> new RoleEntry(role.getName(), role.getDescription(), grantsOf(project, role)))
                .toList();

        return new ProjectFile(ProjectFile.FORMAT, ProjectFile.VERSION, OffsetDateTime.now(clock),
                project.getName(), project.getDescription(), project.getMaxRoles(), routes, roles);
    }

    /**
     * The name the browser saves the export under: "Loja de Livros!" becomes {@code loja-de-livros.json}. No accents,
     * lower case and a dash between words, so it is a safe name on any system and cannot break the header.
     */
    public String fileNameOf(Project project) {
        String slug = Normalizer.normalize(project.getName(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");

        return (slug.isEmpty() ? "projeto" : slug) + ".json";
    }

    public ImportProjectCommand toCommand(UUID clientId, ProjectFile file) {
        List<RouteData> routes = file.routes().stream()
                .map(route -> new RouteData(route.name(), route.httpMethod(), route.path(), route.description()))
                .toList();

        List<RoleData> roles = file.roles().stream()
                .map(role -> new RoleData(role.name(), role.description(), role.grants().stream()
                        .map(grant -> new GrantData(grant.httpMethod(), grant.path()))
                        .toList()))
                .toList();

        return new ImportProjectCommand(clientId, file.name(), file.description(), file.maxRoles(), routes, roles);
    }

    /** Only the active grants: a revoked one is the project's history, not something to recreate. */
    private static List<GrantEntry> grantsOf(Project project, Role role) {
        return role.activePermissions().stream()
                .map(permission -> project.findRoute(permission.getRouteId()))
                .flatMap(Optional::stream)
                .sorted(BY_PATH_THEN_METHOD)
                .map(route -> new GrantEntry(route.getHttpMethod().name(), route.getPath()))
                .toList();
    }
}
