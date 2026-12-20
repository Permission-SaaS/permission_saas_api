package com.saas.permissions.project.application.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.saas.permissions.project.domain.project.Project;
import com.saas.permissions.project.domain.role.Role;
import com.saas.permissions.project.domain.route.Route;
import com.saas.permissions.shared.domain.HttpMethod;

/**
 * The two use cases that {@code permission} calls on the api key path: whether the key's owner owns the project, and
 * whether a role may reach a route of it. Over the fake repository, with a project that has one role granted on one
 * route.
 */
@DisplayName("Use cases of the permission check over a fake repository")
class PermissionCheckUseCasesTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID OTHER_CLIENT = UUID.randomUUID();

    private FakeProjectRepository repository;
    private Project project;
    private Role admin;
    private Route listUsers;

    @BeforeEach
    void setUp() {
        repository = new FakeProjectRepository();

        project = Project.builder().clientId(OWNER).name("Customer Portal").maxRoles(5).build();
        admin = Role.builder().name("ADMIN").build();
        listUsers = Route.builder().name("List users").httpMethod(HttpMethod.GET).path("/users").build();
        project.addRole(admin);
        project.addRoute(listUsers);
        project.grantRouteToRole(admin.getId(), listUsers.getId());

        repository.save(project);
    }

    @Nested
    @DisplayName("CheckProjectOwnerUseCase")
    class CheckProjectOwner {

        private CheckProjectOwnerUseCase checkProjectOwner;

        @BeforeEach
        void setUp() {
            checkProjectOwner = new CheckProjectOwnerUseCase(repository);
        }

        @Test
        @DisplayName("should confirm the owner of the project")
        void shouldConfirmTheOwner() {
            assertThat(checkProjectOwner.execute(OWNER, project.getId())).isTrue();
        }

        @Test
        @DisplayName("should refuse another client")
        void shouldRefuseAnotherClient() {
            assertThat(checkProjectOwner.execute(OTHER_CLIENT, project.getId())).isFalse();
        }

        @Test
        @DisplayName("should refuse a project that does not exist")
        void shouldRefuseAMissingProject() {
            assertThat(checkProjectOwner.execute(OWNER, UUID.randomUUID())).isFalse();
        }

        @Test
        @DisplayName("should refuse a deleted project, even to its owner")
        void shouldRefuseADeletedProject() {
            project.delete();

            assertThat(checkProjectOwner.execute(OWNER, project.getId())).isFalse();
        }
    }

    @Nested
    @DisplayName("CheckRouteAccessUseCase")
    class CheckRouteAccess {

        private CheckRouteAccessUseCase checkRouteAccess;

        @BeforeEach
        void setUp() {
            checkRouteAccess = new CheckRouteAccessUseCase(repository);
        }

        private RouteAccessResult check(String role, String httpMethod, String path) {
            return checkRouteAccess.execute(project.getId(), role, httpMethod, path);
        }

        @Test
        @DisplayName("should grant a role with an active grant on the route, ignoring case")
        void shouldGrantAGrantedRole() {
            assertThat(check("admin", "get", "/USERS")).isEqualTo(RouteAccessResult.GRANTED);
        }

        @Test
        @DisplayName("should refuse a project that does not exist")
        void shouldRefuseAMissingProject() {
            assertThat(checkRouteAccess.execute(UUID.randomUUID(), "ADMIN", "GET", "/users"))
                    .isEqualTo(RouteAccessResult.PROJECT_NOT_FOUND);
        }

        @Test
        @DisplayName("should refuse an inactive project")
        void shouldRefuseAnInactiveProject() {
            project.deactivate();

            assertThat(check("ADMIN", "GET", "/users")).isEqualTo(RouteAccessResult.PROJECT_NOT_FOUND);
        }

        @Test
        @DisplayName("should refuse a deleted project")
        void shouldRefuseADeletedProject() {
            project.delete();

            assertThat(check("ADMIN", "GET", "/users")).isEqualTo(RouteAccessResult.PROJECT_NOT_FOUND);
        }

        @Test
        @DisplayName("should refuse a route the project does not have, also when only the method differs")
        void shouldRefuseAnUnknownRoute() {
            assertThat(check("ADMIN", "GET", "/accounts")).isEqualTo(RouteAccessResult.ROUTE_NOT_FOUND);
            assertThat(check("ADMIN", "POST", "/users")).isEqualTo(RouteAccessResult.ROUTE_NOT_FOUND);
        }

        @Test
        @DisplayName("should refuse an inactive route")
        void shouldRefuseAnInactiveRoute() {
            listUsers.setActive(false);

            assertThat(check("ADMIN", "GET", "/users")).isEqualTo(RouteAccessResult.ROUTE_INACTIVE);
        }

        @Test
        @DisplayName("should refuse a role the project does not have")
        void shouldRefuseAnUnknownRole() {
            assertThat(check("AUDITOR", "GET", "/users")).isEqualTo(RouteAccessResult.ROLE_NOT_FOUND);
        }

        @Test
        @DisplayName("should refuse an inactive role")
        void shouldRefuseAnInactiveRole() {
            admin.setActive(false);

            assertThat(check("ADMIN", "GET", "/users")).isEqualTo(RouteAccessResult.ROLE_INACTIVE);
        }

        @Test
        @DisplayName("should refuse a role that was never granted the route")
        void shouldRefuseARoleWithoutGrant() {
            project.addRole(Role.builder().name("VIEWER").build());

            assertThat(check("VIEWER", "GET", "/users")).isEqualTo(RouteAccessResult.ROLE_HAS_NO_ACCESS_TO_ROUTE);
        }

        @Test
        @DisplayName("should refuse a role whose grant was revoked")
        void shouldRefuseARevokedGrant() {
            project.revokeRouteFromRole(admin.getId(), listUsers.getId());

            assertThat(check("ADMIN", "GET", "/users")).isEqualTo(RouteAccessResult.ROLE_HAS_NO_ACCESS_TO_ROUTE);
        }
    }
}
