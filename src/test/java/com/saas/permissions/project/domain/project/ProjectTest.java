package com.saas.permissions.project.domain.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.saas.permissions.project.domain.project.exception.InvalidProjectDataException;
import com.saas.permissions.project.domain.project.exception.PlanLimitExceededException;
import com.saas.permissions.project.domain.project.exception.ProjectAlreadyDeletedException;
import com.saas.permissions.project.domain.role.Role;

@DisplayName("Project")
class ProjectTest {

    private Project projectWithRoles(int maxRoles, String... roleNames) {
        Project project = Project.builder()
                .name("Customer Portal")
                .description("Original description")
                .maxRoles(maxRoles)
                .build();

        for (String roleName : roleNames) {
            project.addRole(Role.builder().name(roleName).build());
        }

        return project;
    }

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        @DisplayName("should update name, description and role limit")
        void shouldUpdateAllFields() {
            // ARRANGE
            Project project = projectWithRoles(5, "Admin");

            // ACT
            project.update("Internal Portal", "New description", 10);

            // ASSERT
            assertThat(project.getName()).isEqualTo("Internal Portal");
            assertThat(project.getDescription()).isEqualTo("New description");
            assertThat(project.getMaxRoles()).isEqualTo(10);
            assertThat(project.getUpdatedAt()).isNotNull();
        }

        @Test
        @DisplayName("should keep the current value when the field is null")
        void shouldKeepCurrentValueWhenFieldIsNull() {
            // ARRANGE
            Project project = projectWithRoles(5);

            // ACT
            project.update(null, null, 8);

            // ASSERT
            assertThat(project.getName()).isEqualTo("Customer Portal");
            assertThat(project.getDescription()).isEqualTo("Original description");
            assertThat(project.getMaxRoles()).isEqualTo(8);
        }

        @Test
        @DisplayName("should reject a blank name")
        void shouldRejectBlankName() {
            Project project = projectWithRoles(5);

            assertThatThrownBy(() -> project.update("   ", null, null))
                    .isInstanceOf(InvalidProjectDataException.class)
                    .hasMessageContaining("name");
        }

        @Test
        @DisplayName("should reject a blank description")
        void shouldRejectBlankDescription() {
            Project project = projectWithRoles(5);

            assertThatThrownBy(() -> project.update(null, "", null))
                    .isInstanceOf(InvalidProjectDataException.class)
                    .hasMessageContaining("description");
        }

        @Test
        @DisplayName("should reject a zero or negative role limit")
        void shouldRejectNonPositiveMaxRoles() {
            Project project = projectWithRoles(5);

            assertThatThrownBy(() -> project.update(null, null, 0))
                    .isInstanceOf(InvalidProjectDataException.class)
                    .hasMessageContaining("maxRoles");

            assertThatThrownBy(() -> project.update(null, null, -5))
                    .isInstanceOf(InvalidProjectDataException.class)
                    .hasMessageContaining("maxRoles");
        }

        @Test
        @DisplayName("should reject a limit lower than the current number of roles")
        void shouldRejectMaxRolesBelowCurrentRoles() {
            // ARRANGE
            Project project = projectWithRoles(5, "Admin", "Editor", "Reader");

            // ACT + ASSERT
            assertThatThrownBy(() -> project.update(null, null, 2))
                    .isInstanceOf(PlanLimitExceededException.class);
        }

        @Test
        @DisplayName("should accept a limit equal to the current number of roles")
        void shouldAcceptMaxRolesEqualToCurrentRoles() {
            Project project = projectWithRoles(5, "Admin", "Editor");

            project.update(null, null, 2);

            assertThat(project.getMaxRoles()).isEqualTo(2);
        }

        @Test
        @DisplayName("should not change any field when a validation fails")
        void shouldNotMutateAggregateWhenValidationFails() {
            // ARRANGE
            Project project = projectWithRoles(5, "Admin", "Editor", "Reader");
            var updatedAtBefore = project.getUpdatedAt();

            // ACT
            assertThatThrownBy(() -> project.update("Internal Portal", "New description", 2))
                    .isInstanceOf(PlanLimitExceededException.class);

            // ASSERT
            assertThat(project.getName()).isEqualTo("Customer Portal");
            assertThat(project.getDescription()).isEqualTo("Original description");
            assertThat(project.getMaxRoles()).isEqualTo(5);
            assertThat(project.getUpdatedAt()).isEqualTo(updatedAtBefore);
        }

        @Test
        @DisplayName("should reject updating a deleted project")
        void shouldRejectUpdateOnDeletedProject() {
            // ARRANGE
            Project project = projectWithRoles(5);
            project.delete();

            // ACT + ASSERT
            assertThatThrownBy(() -> project.update("Internal Portal", null, null))
                    .isInstanceOf(ProjectAlreadyDeletedException.class);
        }
    }
}
