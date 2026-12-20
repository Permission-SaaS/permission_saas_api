package com.saas.permissions.project.application.route;

import com.saas.permissions.project.application.project.FindProjectByIdUseCase;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.saas.permissions.project.domain.route.Route;
import com.saas.permissions.shared.domain.HttpMethod;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class FindProjectRoutesUseCase {

    private final FindProjectByIdUseCase findProjectByIdUseCase;

    /**
     * Every route of the project, or only those of {@code httpMethod} when it is given. A method that is none of the
     * five finds none.
     */
    public List<Route> execute(UUID clientId, UUID projectId, String httpMethod) {
        boolean everyMethod = httpMethod == null || httpMethod.isBlank();
        Optional<HttpMethod> method = HttpMethod.parse(httpMethod);

        return findProjectByIdUseCase.execute(clientId, projectId).getRoutes().stream()
                .filter(route -> everyMethod || method.filter(route.getHttpMethod()::equals).isPresent())
                .sorted(Comparator.comparing(Route::getPath, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
