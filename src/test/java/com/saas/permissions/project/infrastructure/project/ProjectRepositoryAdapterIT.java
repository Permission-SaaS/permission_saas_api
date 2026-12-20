package com.saas.permissions.project.infrastructure.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.saas.permissions.TestcontainersConfiguration;
import com.saas.permissions.project.domain.project.Project;
import com.saas.permissions.project.domain.project.ProjectRepository;
import com.saas.permissions.project.domain.role.Role;
import com.saas.permissions.project.domain.roleroute.RoleRoute;
import com.saas.permissions.project.domain.route.Route;
import com.saas.permissions.shared.domain.HttpMethod;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("ProjectRepositoryAdapter (IT)")
class ProjectRepositoryAdapterIT {

    @Autowired
    private ProjectRepository projectRepository;

    private Project newProject(String name) {
        return newProject(UUID.randomUUID(), name);
    }

    private Project newProject(UUID clientId, String name) {
        return Project.builder()
                .clientId(clientId)
                .name(name)
                .description("Description of " + name)
                .maxRoles(5)
                .build();
    }

    @Nested
    @DisplayName("one-to-many relationship")
    class OneToMany {

        @Test
        @DisplayName("should save and reload the project with its roles and routes")
        void shouldPersistAggregate() {
            // ARRANGE
            Project project = newProject("Portal " + UUID.randomUUID());
            project.addRole(Role.builder().name("ADMIN").description("Administrator").build());
            project.addRoute(Route.builder().name("List").httpMethod(HttpMethod.GET).path("/products").build());

            // ACT
            projectRepository.save(project);
            Project reloaded = projectRepository.findById(project.getId()).orElseThrow();

            // ASSERT
            assertThat(reloaded.getRoles()).extracting(Role::getName).containsExactly("ADMIN");
            assertThat(reloaded.getRoutes()).extracting(Route::getPath).containsExactly("/products");
            assertThat(reloaded.getRoles().get(0).getProjectId()).isEqualTo(project.getId());
            assertThat(reloaded.getRoutes().get(0).getProjectId()).isEqualTo(project.getId());
        }

        @Test
        @DisplayName("should persist a role added to an already saved project")
        void shouldAppendChildOnUpdate() {
            // ARRANGE
            Project project = newProject("Portal " + UUID.randomUUID());
            project.addRole(Role.builder().name("ADMIN").build());
            projectRepository.save(project);

            // ACT
            Project loaded = projectRepository.findById(project.getId()).orElseThrow();
            loaded.addRole(Role.builder().name("SELLER").build());
            projectRepository.save(loaded);

            // ASSERT
            Project reloaded = projectRepository.findById(project.getId()).orElseThrow();
            assertThat(reloaded.getRoles()).extracting(Role::getName)
                    .containsExactlyInAnyOrder("ADMIN", "SELLER");
        }
    }

    @Nested
    @DisplayName("Role x Route grants with history")
    class RolePermissions {

        @Test
        @DisplayName("should save and reload a route grant to a role")
        void shouldPersistGrant() {
            // ARRANGE
            Project project = newProject("Portal " + UUID.randomUUID());
            Role role = Role.builder().name("SELLER").build();
            Route route = Route.builder().name("List").httpMethod(HttpMethod.GET).path("/products").build();
            project.addRole(role);
            project.addRoute(route);
            project.grantRouteToRole(role.getId(), route.getId());

            // ACT
            projectRepository.save(project);
            Project reloaded = projectRepository.findById(project.getId()).orElseThrow();

            // ASSERT
            Role reloadedRole = reloaded.findRole(role.getId()).orElseThrow();
            assertThat(reloadedRole.hasActiveAccessTo(route.getId())).isTrue();
            assertThat(reloaded.allows(role.getId(), route.getId())).isTrue();
        }

        @Test
        @DisplayName("should keep the revoked grant as history and accept a new grant")
        void shouldKeepRevokedGrantAsHistory() {
            // ARRANGE
            Project project = newProject("Portal " + UUID.randomUUID());
            Role role = Role.builder().name("SELLER").build();
            Route route = Route.builder().name("List").httpMethod(HttpMethod.GET).path("/products").build();
            project.addRole(role);
            project.addRoute(route);
            project.grantRouteToRole(role.getId(), route.getId());
            projectRepository.save(project);

            // ACT
            Project loaded = projectRepository.findById(project.getId()).orElseThrow();
            loaded.revokeRouteFromRole(role.getId(), route.getId());
            loaded.grantRouteToRole(role.getId(), route.getId());
            projectRepository.save(loaded);

            // ASSERT
            Role reloadedRole = projectRepository.findById(project.getId()).orElseThrow()
                    .findRole(role.getId()).orElseThrow();

            assertThat(reloadedRole.getPermissions()).hasSize(2);
            assertThat(reloadedRole.activePermissions()).hasSize(1);
            assertThat(reloadedRole.getPermissions().stream().filter(permission -> !permission.isActive()))
                    .singleElement()
                    .extracting(RoleRoute::getRevokedAt)
                    .isNotNull();
        }

        @Test
        @DisplayName("should deny access to a route without a grant")
        void shouldDenyWithoutGrant() {
            // ARRANGE
            Project project = newProject("Portal " + UUID.randomUUID());
            Role role = Role.builder().name("SELLER").build();
            Route route = Route.builder().name("Remove").httpMethod(HttpMethod.DELETE).path("/products/1").build();
            project.addRole(role);
            project.addRoute(route);

            // ACT
            projectRepository.save(project);
            Project reloaded = projectRepository.findById(project.getId()).orElseThrow();

            // ASSERT
            assertThat(reloaded.allows(role.getId(), route.getId())).isFalse();
        }
    }

    @Nested
    @DisplayName("derived queries")
    class DerivedQueries {

        @Test
        @DisplayName("should filter by part of the name, ignoring case")
        void shouldSearchByName() {
            // ARRANGE
            UUID clientId = UUID.randomUUID();
            String marker = UUID.randomUUID().toString().substring(0, 8);
            projectRepository.save(newProject(clientId, "Accounting " + marker));
            projectRepository.save(newProject(clientId, "Inventory " + marker));

            // ACT
            List<Project> found = projectRepository.searchByName(clientId, "ACCOUNTING " + marker);

            // ASSERT
            assertThat(found).extracting(Project::getName).containsExactly("Accounting " + marker);
        }

        @Test
        @DisplayName("should search only the given client's projects")
        void shouldSearchOnlyTheClientsProjects() {
            // ARRANGE
            UUID clientId = UUID.randomUUID();
            String marker = UUID.randomUUID().toString();
            projectRepository.save(newProject(clientId, "Mine " + marker));
            projectRepository.save(newProject("Someone else's " + marker));

            // ACT
            List<Project> found = projectRepository.searchByName(clientId, marker);

            // ASSERT
            assertThat(found).extracting(Project::getName).containsExactly("Mine " + marker);
        }

        @Test
        @DisplayName("should find a project by id only for its owner, even after a soft delete")
        void shouldFindByIdOnlyForOwner() {
            // ARRANGE
            UUID clientId = UUID.randomUUID();
            Project project = newProject(clientId, "Owned " + UUID.randomUUID());
            projectRepository.save(project);
            project.delete();
            projectRepository.save(project);

            // ACT + ASSERT
            assertThat(projectRepository.findByIdAndClientId(project.getId(), clientId)).isPresent();
            assertThat(projectRepository.findByIdAndClientId(project.getId(), UUID.randomUUID())).isEmpty();
        }

        @Test
        @DisplayName("should not return soft-deleted projects")
        void shouldHideSoftDeleted() {
            // ARRANGE
            String name = "Deleted " + UUID.randomUUID();
            Project project = newProject(name);
            projectRepository.save(project);
            project.delete();
            projectRepository.save(project);

            // ACT
            List<Project> found = projectRepository.searchByName(project.getClientId(), name);

            // ASSERT
            assertThat(found).isEmpty();
            assertThat(projectRepository.findById(project.getId())).isPresent();
        }
    }

    @Nested
    @DisplayName("purge")
    class Purge {

        @Test
        @DisplayName("should cascade the removal to the project's roles and routes")
        void shouldCascadeDelete() {
            // ARRANGE
            Project project = newProject("Disposable " + UUID.randomUUID());
            project.addRole(Role.builder().name("ADMIN").build());
            project.addRoute(Route.builder().name("List").httpMethod(HttpMethod.GET).path("/x").build());
            projectRepository.save(project);

            // ACT
            projectRepository.deleteById(project.getId());

            // ASSERT
            assertThat(projectRepository.findById(project.getId())).isEmpty();
        }
    }
}
