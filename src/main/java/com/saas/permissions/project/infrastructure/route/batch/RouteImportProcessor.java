package com.saas.permissions.project.infrastructure.route.batch;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.saas.permissions.project.application.route.FindProjectRoutesUseCase;
import com.saas.permissions.project.application.route.command.AddRouteToProjectCommand;
import com.saas.permissions.project.domain.route.Route;
import com.saas.permissions.project.domain.route.exception.InvalidRouteDataException;

import lombok.extern.slf4j.Slf4j;

/**
 * The import's rule: takes a raw CSV line and returns the command that creates the route, already normalized, or
 * {@code null} to discard the line. Spring Batch counts each {@code null} as a filtered item and moves on to the next
 * line.
 *
 * <p>
 * The line goes through {@link Route#create}, the same rules as a route created by the API: a line with a field too
 * long for its column is discarded here, instead of failing the whole chunk at the commit and stopping the step.
 *
 * <p>
 * {@code @StepScope}: a new processor for each run, because it keeps state (the routes it has seen) and gets the
 * client and the project from that run's parameters.
 */
@Slf4j
@Component
@StepScope
public class RouteImportProcessor implements ItemProcessor<RouteCsvLine, AddRouteToProjectCommand> {

    private final FindProjectRoutesUseCase findProjectRoutesUseCase;
    private final UUID clientId;
    private final UUID projectId;

    /** The {@link Route#key()} of every route already in the project or earlier in the file. */
    private Set<String> knownRoutes;

    // An explicit constructor: Lombok's @RequiredArgsConstructor would not carry @Value over to the parameters, and the
    // clientId and the projectId would arrive null.
    public RouteImportProcessor(FindProjectRoutesUseCase findProjectRoutesUseCase,
            @Value("#{jobParameters['clientId']}") String clientId,
            @Value("#{jobParameters['projectId']}") String projectId) {
        this.findProjectRoutesUseCase = findProjectRoutesUseCase;
        this.clientId = UUID.fromString(clientId);
        this.projectId = UUID.fromString(projectId);
    }

    @Override
    public AddRouteToProjectCommand process(RouteCsvLine line) {
        Route route;

        try {
            route = Route.create(line.name(), line.httpMethod(), line.path(), line.description());
        } catch (InvalidRouteDataException ex) {
            return discard(line, ex.getMessage());
        }

        if (!knownRoutes().add(route.key())) {
            return discard(line, "route already exists in the project or earlier in the file");
        }

        return new AddRouteToProjectCommand(clientId, projectId, route.getName(), route.getPath(),
                route.getHttpMethod().name(), route.getDescription());
    }

    /** Loaded on the first line only: one query to the project per import, not one per line. */
    private Set<String> knownRoutes() {
        if (knownRoutes == null) {
            knownRoutes = new HashSet<>();
            for (Route route : findProjectRoutesUseCase.execute(clientId, projectId, null)) {
                knownRoutes.add(route.key());
            }
        }
        return knownRoutes;
    }

    private static AddRouteToProjectCommand discard(RouteCsvLine line, String reason) {
        log.info("Route import line discarded ({}): {}", reason, line);
        return null;
    }

}
