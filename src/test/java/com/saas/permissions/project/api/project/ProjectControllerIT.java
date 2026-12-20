package com.saas.permissions.project.api.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;
import com.saas.permissions.TestcontainersConfiguration;

/**
 * The project CRUD over HTTP, from the controller down to a real PostgreSQL.
 *
 * <p>
 * Every test creates its own data with a unique name, so the tests do not depend on each other or on
 * the order they run in.
 *
 * <p>
 * Every request carries a test JWT ({@code jwt()}), since the API requires one. It is built straight into the
 * security context, so it needs no signature and no login. Its {@code sub} is the logged-in client, a new one in each
 * test, so a test only ever sees its own projects.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("Projects API (IT)")
class ProjectControllerIT {

    @Autowired
    private MockMvcTester mvc;

    /** The logged-in client: the {@code sub} of every request's token. */
    private final UUID clientId = UUID.randomUUID();

    private static String uniqueName(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    /** A token of the given client. */
    private static RequestPostProcessor tokenOf(UUID client) {
        return jwt().jwt(token -> token.subject(client.toString()));
    }

    private RequestPostProcessor token() {
        return tokenOf(clientId);
    }

    private MvcTestResult postProject(String json) {
        return postProject(clientId, json);
    }

    private MvcTestResult postProject(UUID client, String json) {
        return mvc.post().with(tokenOf(client)).uri("/projects")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    private String createProject(String name, int maxRoles) throws Exception {
        return createProject(clientId, name, maxRoles);
    }

    private String createProject(UUID client, String name, int maxRoles) throws Exception {
        MvcTestResult result = postProject(client, """
                {"name": "%s", "description": "Created by a test", "maxRoles": %d}
                """.formatted(name, maxRoles));

        assertThat(result).hasStatus(HttpStatus.CREATED);

        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private void addRole(String projectId, String roleName) {
        assertThat(mvc.post().with(token()).uri("/projects/{id}/roles", projectId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s"}
                        """.formatted(roleName)))
                .hasStatus(HttpStatus.CREATED);
    }

    private MvcTestResult putProject(String projectId, String json) {
        return putProject(clientId, projectId, json);
    }

    private MvcTestResult putProject(UUID client, String projectId, String json) {
        return mvc.put().with(tokenOf(client)).uri("/projects/{id}", projectId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    @Nested
    @DisplayName("POST /projects")
    class Create {

        @Test
        @DisplayName("should create a project and return 201 with its location")
        void shouldCreateProject() throws Exception {
            // ARRANGE
            String name = uniqueName("Customer Portal");

            // ACT
            MvcTestResult result = postProject("""
                    {"name": "%s", "description": "Main portal", "maxRoles": 5}
                    """.formatted(name));

            // ASSERT
            assertThat(result).hasStatus(HttpStatus.CREATED);
            String id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
            assertThat(result).headers().hasValue("Location", "/projects/" + id);
            assertThat(result).bodyJson().extractingPath("$.name").isEqualTo(name);
            assertThat(result).bodyJson().extractingPath("$.maxRoles").asNumber().isEqualTo(5);
            assertThat(result).bodyJson().extractingPath("$.active").isEqualTo(true);
            assertThat(result).bodyJson().extractingPath("$.clientId").isEqualTo(clientId.toString());
        }

        @Test
        @DisplayName("should return 400 when the name is blank")
        void shouldRejectBlankName() {
            MvcTestResult result = postProject("""
                    {"name": " ", "maxRoles": 5}
                    """);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.message").asString().contains("name");
        }

        @Test
        @DisplayName("should return 400 when maxRoles is lower than 1")
        void shouldRejectMaxRolesBelowOne() {
            MvcTestResult result = postProject("""
                    {"name": "%s", "maxRoles": 0}
                    """.formatted(uniqueName("Inventory")));

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.message").asString().contains("maxRoles");
        }

        @Test
        @DisplayName("should return 400 when the body is not valid JSON")
        void shouldRejectMalformedBody() {
            assertThat(postProject("{\"name\": ")).hasStatus(HttpStatus.BAD_REQUEST);
        }
    }

    @Nested
    @DisplayName("GET /projects")
    class Read {

        @Test
        @DisplayName("should return the project by its id")
        void shouldReturnProjectById() throws Exception {
            String name = uniqueName("Billing");
            String id = createProject(name, 3);

            assertThat(mvc.get().with(token()).uri("/projects/{id}", id))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$.name").isEqualTo(name);
        }

        @Test
        @DisplayName("should return 404 when the project does not exist")
        void shouldReturn404ForUnknownProject() {
            assertThat(mvc.get().with(token()).uri("/projects/{id}", UUID.randomUUID()))
                    .hasStatus(HttpStatus.NOT_FOUND);
        }

        @Test
        @DisplayName("should find projects by part of the name, ignoring case")
        void shouldSearchByName() throws Exception {
            String marker = UUID.randomUUID().toString();
            createProject("Accounting " + marker, 3);
            createProject("Inventory " + marker, 3);

            assertThat(mvc.get().with(token()).uri("/projects").param("name", "ACCOUNTING " + marker))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$[*].name").asArray().containsExactly("Accounting " + marker);
        }

        @Test
        @DisplayName("should not list deleted projects")
        void shouldNotListDeletedProjects() throws Exception {
            String name = uniqueName("Deleted");
            String id = createProject(name, 3);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NO_CONTENT);

            assertThat(mvc.get().with(token()).uri("/projects").param("name", name))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$").asArray().isEmpty();
        }
    }

    @Nested
    @DisplayName("PUT /projects/{id}")
    class Update {

        @Test
        @DisplayName("should update the name, the description and the role limit")
        void shouldUpdateAllFields() throws Exception {
            String id = createProject(uniqueName("Internal Portal"), 3);
            String newName = uniqueName("Renamed Portal");

            MvcTestResult result = putProject(id, """
                    {"name": "%s", "description": "New description", "maxRoles": 10}
                    """.formatted(newName));

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.name").isEqualTo(newName);
            assertThat(result).bodyJson().extractingPath("$.description").isEqualTo("New description");
            assertThat(result).bodyJson().extractingPath("$.maxRoles").asNumber().isEqualTo(10);
        }

        @Test
        @DisplayName("should keep the fields that are not sent")
        void shouldKeepFieldsNotSent() throws Exception {
            String name = uniqueName("Partial");
            String id = createProject(name, 3);

            MvcTestResult result = putProject(id, """
                    {"maxRoles": 7}
                    """);

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.name").isEqualTo(name);
            assertThat(result).bodyJson().extractingPath("$.description").isEqualTo("Created by a test");
            assertThat(result).bodyJson().extractingPath("$.maxRoles").asNumber().isEqualTo(7);
        }

        @Test
        @DisplayName("should return 400 when the name is blank")
        void shouldRejectBlankName() throws Exception {
            String id = createProject(uniqueName("Blank"), 3);

            assertThat(putProject(id, """
                    {"name": "  "}
                    """)).hasStatus(HttpStatus.BAD_REQUEST);
        }

        @Test
        @DisplayName("should return 409 when the role limit is lower than the current number of roles")
        void shouldRejectLimitBelowCurrentRoles() throws Exception {
            // ARRANGE
            String id = createProject(uniqueName("Limited"), 5);
            addRole(id, "ADMIN");
            addRole(id, "EDITOR");

            // ACT
            MvcTestResult result = putProject(id, """
                    {"maxRoles": 1}
                    """);

            // ASSERT
            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat(mvc.get().with(token()).uri("/projects/{id}", id))
                    .bodyJson().extractingPath("$.maxRoles").asNumber().isEqualTo(5);
        }

        @Test
        @DisplayName("should return 404 when the project does not exist")
        void shouldReturn404ForUnknownProject() {
            assertThat(putProject(UUID.randomUUID().toString(), """
                    {"maxRoles": 3}
                    """)).hasStatus(HttpStatus.NOT_FOUND);
        }

        @Test
        @DisplayName("should return 404 when the project was deleted")
        void shouldReturn404ForDeletedProject() throws Exception {
            String id = createProject(uniqueName("Gone"), 3);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NO_CONTENT);

            assertThat(putProject(id, """
                    {"maxRoles": 3}
                    """)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("DELETE /projects/{id}")
    class Delete {

        @Test
        @DisplayName("should soft delete the project, which then answers 404")
        void shouldSoftDelete() throws Exception {
            String id = createProject(uniqueName("Temporary"), 3);

            assertThat(mvc.delete().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(mvc.get().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NOT_FOUND);
        }

        @Test
        @DisplayName("should return 404 when the project is deleted twice")
        void shouldReturn404OnSecondDelete() throws Exception {
            String id = createProject(uniqueName("Twice"), 3);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NO_CONTENT);

            assertThat(mvc.delete().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("DELETE /projects/{id}/purge")
    class Purge {

        @Test
        @DisplayName("should remove the project for good")
        void shouldPurge() throws Exception {
            String id = createProject(uniqueName("Disposable"), 3);
            addRole(id, "ADMIN");

            assertThat(mvc.delete().with(token()).uri("/projects/{id}/purge", id)).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(mvc.get().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}/purge", id)).hasStatus(HttpStatus.NOT_FOUND);
        }

        @Test
        @DisplayName("should also remove a project that was soft deleted")
        void shouldPurgeSoftDeletedProject() throws Exception {
            String id = createProject(uniqueName("Deleted first"), 3);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NO_CONTENT);

            assertThat(mvc.delete().with(token()).uri("/projects/{id}/purge", id)).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}/purge", id)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("owner rule")
    class OwnerRule {

        /** The client that owns the project in each test; {@code clientId} plays someone else. */
        private final UUID owner = UUID.randomUUID();

        @Test
        @DisplayName("should take the owner from the token and ignore a clientId sent in the body")
        void shouldTakeOwnerFromToken() {
            // ACT
            MvcTestResult result = postProject("""
                    {"clientId": "%s", "name": "%s", "maxRoles": 3}
                    """.formatted(owner, uniqueName("Hijack")));

            // ASSERT
            assertThat(result).hasStatus(HttpStatus.CREATED);
            assertThat(result).bodyJson().extractingPath("$.clientId").isEqualTo(clientId.toString());
        }

        @Test
        @DisplayName("should list only the logged-in client's projects")
        void shouldListOnlyOwnProjects() throws Exception {
            // ARRANGE
            String marker = UUID.randomUUID().toString();
            createProject(owner, "Theirs " + marker, 3);
            createProject("Mine " + marker, 3);

            // ACT + ASSERT
            assertThat(mvc.get().with(token()).uri("/projects").param("name", marker))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$[*].name").asArray().containsExactly("Mine " + marker);
        }

        @Test
        @DisplayName("should answer 404 to another client's project, with the same body as an unknown id")
        void shouldHideAnotherClientsProject() throws Exception {
            // ARRANGE
            String id = createProject(owner, uniqueName("Private"), 3);

            // ACT + ASSERT
            assertThat(mvc.get().with(token()).uri("/projects/{id}", id))
                    .hasStatus(HttpStatus.NOT_FOUND)
                    .bodyJson().extractingPath("$.message").isEqualTo("Project not found: " + id);
        }

        @Test
        @DisplayName("should answer 404 to changing, deleting or purging another client's project, and keep it")
        void shouldNotChangeAnotherClientsProject() throws Exception {
            // ARRANGE
            String name = uniqueName("Untouchable");
            String id = createProject(owner, name, 3);

            // ACT + ASSERT
            assertThat(putProject(id, """
                    {"name": "Taken over"}
                    """)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}", id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.delete().with(token()).uri("/projects/{id}/purge", id)).hasStatus(HttpStatus.NOT_FOUND);

            assertThat(mvc.get().with(tokenOf(owner)).uri("/projects/{id}", id))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$.name").isEqualTo(name);
        }

        @Test
        @DisplayName("should answer 404 to another client's project in its roles, routes, grants and route import")
        void shouldHideAnotherClientsProjectInItsSubresources() throws Exception {
            // ARRANGE: the owner's project with a role, a route and a grant between them
            String id = createProject(owner, uniqueName("Guarded"), 3);
            String roleId = createdId(mvc.post().with(tokenOf(owner)).uri("/projects/{id}/roles", id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Admin"}
                            """)
                    .exchange());
            String routeId = createdId(mvc.post().with(tokenOf(owner)).uri("/projects/{id}/routes", id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "List users", "httpMethod": "GET", "path": "/users"}
                            """)
                    .exchange());
            String grant = "/projects/{id}/roles/{roleId}/routes/{routeId}";
            assertThat(mvc.post().with(tokenOf(owner)).uri(grant, id, roleId, routeId)).hasStatus(HttpStatus.CREATED);

            // ACT + ASSERT
            assertThat(mvc.post().with(token()).uri("/projects/{id}/roles", id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Intruder"}
                            """))
                    .hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.post().with(token()).uri("/projects/{id}/routes", id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Backdoor", "httpMethod": "POST", "path": "/backdoor"}
                            """))
                    .hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.get().with(token()).uri("/projects/{id}/routes", id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.post().with(token()).uri("/projects/{id}/routes/import", id).multipart()
                    .file("file", csv("Backdoor,POST,/backdoor,Imported")))
                    .hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.post().with(token()).uri(grant, id, roleId, routeId)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.delete().with(token()).uri(grant, id, roleId, routeId)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(mvc.get().with(token()).uri("/projects/{id}/roles/{roleId}/routes", id, roleId))
                    .hasStatus(HttpStatus.NOT_FOUND);

            // ...and the owner's project is as it was: one role, one route, the grant still active
            MvcTestResult project = mvc.get().with(tokenOf(owner)).uri("/projects/{id}", id).exchange();
            assertThat(project).bodyJson().extractingPath("$.roles[*].name").asArray().containsExactly("Admin");
            assertThat(project).bodyJson().extractingPath("$.routes[*].path").asArray().containsExactly("/users");
            assertThat(project).bodyJson().extractingPath("$.roles[0].permissions[*].active").asArray()
                    .containsExactly(true);
        }

        @Test
        @DisplayName("should import a CSV into the logged-in client's own project")
        void shouldImportRoutesIntoOwnProject() throws Exception {
            // ARRANGE
            String id = createProject(uniqueName("Imported"), 3);

            // ACT: the job writes each route through the owner rule, with the client from the token
            MvcTestResult result = mvc.post().with(token()).uri("/projects/{id}/routes/import", id).multipart()
                    .file("file", csv("List orders,GET,/orders,All orders", "Create order,post,/orders,"))
                    .exchange();

            // ASSERT
            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
            assertThat(result).bodyJson().extractingPath("$.imported").isEqualTo(2);
            assertThat(mvc.get().with(token()).uri("/projects/{id}/routes", id))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$[*].httpMethod").asArray().containsExactlyInAnyOrder("GET", "POST");
        }

        @Test
        @DisplayName("should normalize the paths of a CSV and discard a line too long for its column")
        void shouldNormalizePathsAndDiscardTooLongLines() throws Exception {
            // ARRANGE
            String id = createProject(uniqueName("Normalized"), 3);
            String tooLongName = "N".repeat(81);

            // ACT: "orders/" is "/orders" once normalized, so the third line repeats the first
            MvcTestResult result = mvc.post().with(token()).uri("/projects/{id}/routes/import", id).multipart()
                    .file("file", csv("List orders,GET,orders/,All orders",
                            tooLongName + ",GET,/reports,Too long",
                            "Same orders,get,/orders,Repeated"))
                    .exchange();

            // ASSERT: the long name is discarded instead of failing the whole step
            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
            assertThat(result).bodyJson().extractingPath("$.imported").isEqualTo(1);
            assertThat(result).bodyJson().extractingPath("$.discarded").isEqualTo(2);
            assertThat(mvc.get().with(token()).uri("/projects/{id}/routes", id))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$[*].path").asArray().containsExactly("/orders");
        }

        /** A route CSV with the header the import skips. */
        private static byte[] csv(String... lines) {
            return ("name,httpMethod,path,description\n" + String.join("\n", lines) + "\n")
                    .getBytes(StandardCharsets.UTF_8);
        }

        private static String createdId(MvcTestResult result) throws Exception {
            assertThat(result).hasStatus(HttpStatus.CREATED);
            return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        }
    }

    @Nested
    @DisplayName("client errors")
    class ClientErrors {

        @Test
        @DisplayName("should return 400 when the id in the path is not a UUID")
        void shouldReturn400ForInvalidId() {
            assertThat(mvc.get().with(token()).uri("/projects/not-a-uuid"))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.status").asNumber().isEqualTo(400);
        }

        @Test
        @DisplayName("should return 405 when the HTTP method is not supported")
        void shouldReturn405ForUnsupportedMethod() {
            assertThat(mvc.patch().with(token()).uri("/projects"))
                    .hasStatus(HttpStatus.METHOD_NOT_ALLOWED)
                    .bodyJson().extractingPath("$.status").asNumber().isEqualTo(405);
        }

        @Test
        @DisplayName("should return 404 when the URL does not exist")
        void shouldReturn404ForUnknownUrl() {
            assertThat(mvc.get().with(token()).uri("/does-not-exist"))
                    .hasStatus(HttpStatus.NOT_FOUND)
                    .bodyJson().extractingPath("$.status").asNumber().isEqualTo(404);
        }

        @Test
        @DisplayName("should return 415 when the body is not JSON")
        void shouldReturn415ForUnsupportedContentType() {
            assertThat(mvc.post().with(token()).uri("/projects").contentType(MediaType.TEXT_PLAIN).content("name=x"))
                    .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                    .bodyJson().extractingPath("$.status").asNumber().isEqualTo(415);
        }
    }
}
