package com.saas.permissions.project.application.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.saas.permissions.project.application.project.query.SearchProjectsQuery;
import com.saas.permissions.project.application.route.FindProjectRoutesUseCase;
import com.saas.permissions.project.domain.project.Project;
import com.saas.permissions.project.domain.project.ProjectRepository;
import com.saas.permissions.project.domain.project.exception.ProjectNotFoundException;
import com.saas.permissions.project.domain.route.Route;

@DisplayName("Project use cases over a fake repository")
class ProjectUseCasesTest {

    private static class FakeProjectRepository implements ProjectRepository {

        private final Map<UUID, Project> projects = new LinkedHashMap<>();

        @Override
        public Project save(Project project) {
            projects.put(project.getId(), project);
            return project;
        }

        @Override
        public Optional<Project> findById(UUID id) {
            return Optional.ofNullable(projects.get(id));
        }

        @Override
        public Optional<Project> findByIdAndClientId(UUID id, UUID clientId) {
            return findById(id).filter(project -> clientId.equals(project.getClientId()));
        }

        @Override
        public List<Project> searchByName(UUID clientId, String name) {
            String term = name == null ? "" : name.strip().toLowerCase();

            return projects.values().stream()
                    .filter(project -> clientId.equals(project.getClientId()))
                    .filter(project -> project.getDeletedAt() == null)
                    .filter(project -> project.getName().toLowerCase().contains(term))
                    .sorted(Comparator.comparing(Project::getName, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }

        @Override
        public void deleteById(UUID id) {
            projects.remove(id);
        }

        boolean contains(UUID id) {
            return projects.containsKey(id);
        }
    }

    /** The logged-in client in every test, and another one, to prove the owner rule. */
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID OTHER_CLIENT = UUID.randomUUID();

    private FakeProjectRepository repository;
    private FindProjectByIdUseCase findProjectById;
    private DeleteProjectUseCase deleteProject;
    private PurgeProjectUseCase purgeProject;
    private SearchProjectsUseCase searchProjects;
    private FindProjectRoutesUseCase findProjectRoutes;

    @BeforeEach
    void setUp() {
        repository = new FakeProjectRepository();
        findProjectById = new FindProjectByIdUseCase(repository);
        deleteProject = new DeleteProjectUseCase(findProjectById, repository);
        purgeProject = new PurgeProjectUseCase(repository);
        searchProjects = new SearchProjectsUseCase(repository);
        findProjectRoutes = new FindProjectRoutesUseCase(findProjectById);
    }

    private Project persist(String name, boolean active) {
        return persist(OWNER, name, active);
    }

    private Project persist(UUID clientId, String name, boolean active) {
        Project project = Project.builder()
                .clientId(clientId)
                .name(name)
                .description("Description of " + name)
                .maxRoles(5)
                .build();

        if (!active) {
            project.deactivate();
        }

        return repository.save(project);
    }

    @Nested
    @DisplayName("FindProjectByIdUseCase")
    class FindById {

        @Test
        @DisplayName("should return a project of the logged-in client")
        void shouldReturnOwnProject() {
            Project project = persist("Customer Portal", true);

            assertThat(findProjectById.execute(OWNER, project.getId())).isSameAs(project);
        }

        @Test
        @DisplayName("should treat another client's project as missing")
        void shouldHideAnotherClientsProject() {
            // ARRANGE
            Project project = persist(OTHER_CLIENT, "Customer Portal", true);

            // ACT + ASSERT
            assertThatThrownBy(() -> findProjectById.execute(OWNER, project.getId()))
                    .isInstanceOf(ProjectNotFoundException.class)
                    .hasMessage("Project not found: " + project.getId());
        }

        @Test
        @DisplayName("should treat a deleted project as missing")
        void shouldHideDeletedProject() {
            // ARRANGE
            Project project = persist("Customer Portal", true);
            project.delete();

            // ACT + ASSERT
            assertThatThrownBy(() -> findProjectById.execute(OWNER, project.getId()))
                    .isInstanceOf(ProjectNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("DeleteProjectUseCase")
    class Delete {

        @Test
        @DisplayName("should mark the project as deleted without removing it from the map")
        void shouldSoftDelete() {
            // ARRANGE
            Project project = persist("Customer Portal", true);

            // ACT
            deleteProject.execute(OWNER, project.getId());

            // ASSERT
            assertThat(project.getDeletedAt()).isNotNull();
            assertThat(project.isActive()).isFalse();
            assertThat(repository.contains(project.getId())).isTrue();
        }

        @Test
        @DisplayName("should treat an already deleted project as missing")
        void shouldRejectSecondDelete() {
            // ARRANGE
            Project project = persist("Customer Portal", true);
            deleteProject.execute(OWNER, project.getId());

            // ACT + ASSERT
            assertThatThrownBy(() -> deleteProject.execute(OWNER, project.getId()))
                    .isInstanceOf(ProjectNotFoundException.class);
        }

        @Test
        @DisplayName("should fail for an unknown id")
        void shouldRejectUnknownId() {
            assertThatThrownBy(() -> deleteProject.execute(OWNER, UUID.randomUUID()))
                    .isInstanceOf(ProjectNotFoundException.class);
        }

        @Test
        @DisplayName("should not delete another client's project")
        void shouldNotDeleteAnotherClientsProject() {
            // ARRANGE
            Project project = persist(OTHER_CLIENT, "Customer Portal", true);

            // ACT + ASSERT
            assertThatThrownBy(() -> deleteProject.execute(OWNER, project.getId()))
                    .isInstanceOf(ProjectNotFoundException.class);
            assertThat(project.getDeletedAt()).isNull();
        }
    }

    @Nested
    @DisplayName("PurgeProjectUseCase")
    class Purge {

        @Test
        @DisplayName("should also remove a project that was already soft deleted")
        void shouldPurgeSoftDeletedProject() {
            // ARRANGE
            Project project = persist("Customer Portal", true);
            deleteProject.execute(OWNER, project.getId());

            // ACT
            purgeProject.execute(OWNER, project.getId());

            // ASSERT
            assertThat(repository.contains(project.getId())).isFalse();
        }

        @Test
        @DisplayName("should not remove another client's project")
        void shouldNotPurgeAnotherClientsProject() {
            // ARRANGE
            Project project = persist(OTHER_CLIENT, "Customer Portal", true);

            // ACT + ASSERT
            assertThatThrownBy(() -> purgeProject.execute(OWNER, project.getId()))
                    .isInstanceOf(ProjectNotFoundException.class);
            assertThat(repository.contains(project.getId())).isTrue();
        }
    }

    @Nested
    @DisplayName("SearchProjectsUseCase")
    class Search {

        @Test
        @DisplayName("should filter by part of the name, ignoring case")
        void shouldFilterByName() {
            // ARRANGE
            persist("Customer Portal", true);
            persist("Analytics App", true);

            // ACT
            List<Project> found = searchProjects.execute(new SearchProjectsQuery(OWNER, "PORTAL", null));

            // ASSERT
            assertThat(found).extracting(Project::getName).containsExactly("Customer Portal");
        }

        @Test
        @DisplayName("should return the projects in alphabetical order")
        void shouldSortByName() {
            // ARRANGE
            persist("Customer Portal", true);
            persist("Analytics App", true);

            // ACT
            List<Project> found = searchProjects.execute(new SearchProjectsQuery(OWNER, null, null));

            // ASSERT
            assertThat(found).extracting(Project::getName)
                    .containsExactly("Analytics App", "Customer Portal");
        }

        @Test
        @DisplayName("should return only active projects when asked")
        void shouldFilterByActiveFlag() {
            // ARRANGE
            persist("Customer Portal", true);
            persist("Analytics App", false);

            // ACT
            List<Project> found = searchProjects.execute(new SearchProjectsQuery(OWNER, null, true));

            // ASSERT
            assertThat(found).extracting(Project::getName).containsExactly("Customer Portal");
        }

        @Test
        @DisplayName("should not return deleted projects")
        void shouldHideDeletedProjects() {
            // ARRANGE
            Project project = persist("Customer Portal", true);
            deleteProject.execute(OWNER, project.getId());

            // ACT
            List<Project> found = searchProjects.execute(new SearchProjectsQuery(OWNER, null, null));

            // ASSERT
            assertThat(found).isEmpty();
        }

        @Test
        @DisplayName("should return only the logged-in client's projects")
        void shouldReturnOnlyOwnProjects() {
            // ARRANGE
            persist("Customer Portal", true);
            persist(OTHER_CLIENT, "Partner Portal", true);

            // ACT
            List<Project> found = searchProjects.execute(new SearchProjectsQuery(OWNER, "portal", null));

            // ASSERT
            assertThat(found).extracting(Project::getName).containsExactly("Customer Portal");
        }
    }

    @Nested
    @DisplayName("FindProjectRoutesUseCase")
    class Routes {

        @Test
        @DisplayName("should filter routes by HTTP method and sort them by path")
        void shouldFilterAndSortRoutes() {
            // ARRANGE
            Project project = persist("Customer Portal", true);
            project.addRoute(Route.builder().name("List users").httpMethod("GET").path("/users").build());
            project.addRoute(Route.builder().name("Create user").httpMethod("POST").path("/users").build());
            project.addRoute(Route.builder().name("List accounts").httpMethod("get").path("/accounts").build());

            // ACT
            List<Route> found = findProjectRoutes.execute(OWNER, project.getId(), "GET");

            // ASSERT
            assertThat(found).extracting(Route::getPath).containsExactly("/accounts", "/users");
        }

        @Test
        @DisplayName("should return every route when no method is given")
        void shouldReturnAllRoutesWithoutFilter() {
            // ARRANGE
            Project project = persist("Customer Portal", true);
            project.addRoute(Route.builder().name("List users").httpMethod("GET").path("/users").build());
            project.addRoute(Route.builder().name("Create user").httpMethod("POST").path("/users").build());

            // ACT
            List<Route> found = findProjectRoutes.execute(OWNER, project.getId(), null);

            // ASSERT
            assertThat(found).hasSize(2);
        }
    }
}
