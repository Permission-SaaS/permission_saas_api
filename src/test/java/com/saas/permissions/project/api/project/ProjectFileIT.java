package com.saas.permissions.project.api.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;
import com.saas.permissions.TestcontainersConfiguration;

/**
 * The project export and import over HTTP, down to a real PostgreSQL.
 *
 * <p>
 * Like {@code ProjectControllerIT}, every request carries an unsigned test JWT whose {@code sub} is a new client in
 * each test, so a test only sees its own projects. {@code SecurityIT} covers the same endpoints with real tokens.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("Project export and import (IT)")
class ProjectFileIT {

    @Autowired
    private MockMvcTester mvc;

    /** The logged-in client: the {@code sub} of every request's token. */
    private final UUID clientId = UUID.randomUUID();

    private static String uniqueName(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    private static RequestPostProcessor tokenOf(UUID client) {
        return jwt().jwt(token -> token.subject(client.toString()));
    }

    private RequestPostProcessor token() {
        return tokenOf(clientId);
    }

    private String created(MvcTestResult result) throws Exception {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private String postJson(String uri, String json, Object... variables) throws Exception {
        return created(mvc.post().with(token()).uri(uri, variables)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange());
    }

    /**
     * A project with two routes and two roles. The Admin may call both routes; the Viewer was granted both, and then
     * the POST was revoked, so the export must carry only its GET.
     */
    private String createSampleProject(String name) throws Exception {
        String id = postJson("/projects", """
                {"name": "%s", "description": "Orders API", "maxRoles": 3}
                """.formatted(name));
        String list = postJson("/projects/{id}/routes", """
                {"name": "List orders", "httpMethod": "GET", "path": "/orders", "description": "All orders"}
                """, id);
        String create = postJson("/projects/{id}/routes", """
                {"name": "Create order", "httpMethod": "POST", "path": "/orders"}
                """, id);
        String admin = postJson("/projects/{id}/roles", """
                {"name": "Admin", "description": "Everything"}
                """, id);
        String viewer = postJson("/projects/{id}/roles", """
                {"name": "Viewer"}
                """, id);

        String grant = "/projects/{id}/roles/{roleId}/routes/{routeId}";
        for (String[] pair : new String[][]{{admin, list}, {admin, create}, {viewer, list}, {viewer, create}}) {
            assertThat(mvc.post().with(token()).uri(grant, id, pair[0], pair[1])).hasStatus(HttpStatus.CREATED);
        }
        assertThat(mvc.delete().with(token()).uri(grant, id, viewer, create)).hasStatus(HttpStatus.NO_CONTENT);

        return id;
    }

    private MvcTestResult export(UUID client, String projectId) {
        return mvc.get().with(tokenOf(client)).uri("/projects/{id}/export", projectId).exchange();
    }

    private MvcTestResult importFile(String json) {
        return mvc.post().with(token()).uri("/projects/import")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    /** A minimal valid file, with the given routes and roles as JSON arrays. */
    private static String file(String name, int maxRoles, String routes, String roles) {
        return """
                {"format": "permission-saas/project", "version": 1, "name": "%s", "maxRoles": %d,
                 "routes": %s, "roles": %s}
                """.formatted(name, maxRoles, routes, roles);
    }

    /** The client's projects with this name: none when an import was refused. */
    private MvcTestResult projectsNamed(String name) {
        return mvc.get().with(token()).uri("/projects?name={name}", name).exchange();
    }

    @Nested
    @DisplayName("GET /projects/{id}/export")
    class Export {

        @Test
        @DisplayName("should download the project with its routes, roles and active grants, without ids or owner")
        void shouldExportTheWholeProject() throws Exception {
            // ARRANGE
            String id = createSampleProject(uniqueName("Café Rápido"));

            // ACT
            MvcTestResult result = export(clientId, id);

            // ASSERT: a file to save, named after the project
            assertThat(result).hasStatusOk();
            assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                    .startsWith("attachment; filename=\"cafe-rapido-")
                    .endsWith(".json\"");

            assertThat(result).bodyJson().extractingPath("$.format").isEqualTo("permission-saas/project");
            assertThat(result).bodyJson().extractingPath("$.version").asNumber().isEqualTo(1);
            assertThat(result).bodyJson().extractingPath("$.maxRoles").asNumber().isEqualTo(3);
            assertThat(result).bodyJson().extractingPath("$.routes[*].httpMethod").asArray()
                    .containsExactly("GET", "POST");
            assertThat(result).bodyJson().extractingPath("$.routes[0].description").isEqualTo("All orders");
            assertThat(result).bodyJson().extractingPath("$.roles[*].name").asArray()
                    .containsExactly("Admin", "Viewer");
            assertThat(result).bodyJson().extractingPath("$.roles[0].grants[*].httpMethod").asArray()
                    .containsExactly("GET", "POST");

            // ...the Viewer's revoked grant stays out
            assertThat(result).bodyJson().extractingPath("$.roles[1].grants[*].httpMethod").asArray()
                    .containsExactly("GET");

            // ...and nothing that ties the file to this database or this client
            assertThat(result).bodyJson().doesNotHavePath("$.id");
            assertThat(result).bodyJson().doesNotHavePath("$.clientId");
            assertThat(result).bodyJson().doesNotHavePath("$.routes[0].id");
        }

        @Test
        @DisplayName("should answer 404 to another client's project and to a deleted one")
        void shouldHideProjectsTheClientCannotSee() throws Exception {
            // ARRANGE
            String id = createSampleProject(uniqueName("Guarded"));
            String deleted = createSampleProject(uniqueName("Deleted"));
            assertThat(mvc.delete().with(token()).uri("/projects/{id}", deleted)).hasStatus(HttpStatus.NO_CONTENT);

            // ACT + ASSERT
            assertThat(export(UUID.randomUUID(), id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(export(clientId, deleted)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("POST /projects/import")
    class ImportFile {

        @Test
        @DisplayName("should create a new project equal to the exported one")
        void shouldImportWhatWasExported() throws Exception {
            // ARRANGE
            String original = createSampleProject(uniqueName("Round trip"));
            String exported = export(clientId, original).getResponse().getContentAsString();

            // ACT
            MvcTestResult result = importFile(exported);

            // ASSERT: a new project...
            String imported = created(result);
            assertThat(imported).isNotEqualTo(original);
            assertThat(result).headers().hasValue("Location", "/projects/" + imported);
            assertThat(result).bodyJson().extractingPath("$.clientId").isEqualTo(clientId.toString());

            // ...whose export is the same file, but for the time it was written
            String reexported = export(clientId, imported).getResponse().getContentAsString();
            assertThat(JsonPath.parse(reexported).delete("$.exportedAt").jsonString())
                    .isEqualTo(JsonPath.parse(exported).delete("$.exportedAt").jsonString());
        }

        @Test
        @DisplayName("should give the project to the client of the token, even when the file names another")
        void shouldTakeTheOwnerFromTheToken() throws Exception {
            // ARRANGE
            String name = uniqueName("Hijack");
            String json = file(name, 1, "[]", "[]").replaceFirst("\\{",
                    "{\"clientId\": \"" + UUID.randomUUID() + "\", ");

            // ACT
            MvcTestResult result = importFile(json);

            // ASSERT
            assertThat(result).hasStatus(HttpStatus.CREATED);
            assertThat(result).bodyJson().extractingPath("$.clientId").isEqualTo(clientId.toString());
        }

        @Test
        @DisplayName("should normalize the paths, so a grant finds its route written another way")
        void shouldNormalizeThePaths() throws Exception {
            // ACT
            MvcTestResult result = importFile(file(uniqueName("Normalized"), 1, """
                    [{"name": "List orders", "httpMethod": "get", "path": "orders/"}]
                    """, """
                    [{"name": "Viewer", "grants": [{"httpMethod": "GET", "path": "/Orders"}]}]
                    """));

            // ASSERT
            assertThat(result).hasStatus(HttpStatus.CREATED);
            assertThat(result).bodyJson().extractingPath("$.routes[0].path").isEqualTo("/orders");
            assertThat(result).bodyJson().extractingPath("$.roles[0].permissions[*].active").asArray()
                    .containsExactly(true);
        }

        @Test
        @DisplayName("should answer 400 to a JSON that is not a project file")
        void shouldRejectAnotherFormat() throws Exception {
            MvcTestResult wrongFormat = importFile(file("Other", 1, "[]", "[]")
                    .replace("permission-saas/project", "spreadsheet"));
            MvcTestResult newerVersion = importFile(file("Other", 1, "[]", "[]")
                    .replace("\"version\": 1", "\"version\": 2"));
            MvcTestResult missingFields = importFile("""
                    {"format": "permission-saas/project", "version": 1, "maxRoles": 1, "roles": []}
                    """);

            assertThat(wrongFormat).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(wrongFormat).bodyJson().extractingPath("$.message").asString().contains("format");
            assertThat(newerVersion).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(newerVersion).bodyJson().extractingPath("$.message").asString().contains("version");
            assertThat(missingFields).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(missingFields).bodyJson().extractingPath("$.message").asString()
                    .contains("name").contains("routes");
        }

        @Test
        @DisplayName("should answer 400 to a field over its size or a method that is none of the five")
        void shouldRejectInvalidFields() {
            MvcTestResult result = importFile(file(uniqueName("Invalid"), 1, """
                    [{"name": "%s", "httpMethod": "TRACE", "path": "/orders"}]
                    """.formatted("N".repeat(81)), "[]"));

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.message").asString()
                    .contains("routes[0].name").contains("routes[0].httpMethod");
        }

        @Test
        @DisplayName("should refuse the whole file when a grant names a route the file does not have")
        void shouldRejectAGrantToAMissingRoute() throws Exception {
            // ARRANGE
            String name = uniqueName("Broken grant");

            // ACT
            MvcTestResult result = importFile(file(name, 1, """
                    [{"name": "List orders", "httpMethod": "GET", "path": "/orders"}]
                    """, """
                    [{"name": "Viewer", "grants": [{"httpMethod": "DELETE", "path": "/orders"}]}]
                    """));

            // ASSERT: 400, and not even the project or its route was saved
            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.message").asString()
                    .contains("Viewer").contains("DELETE /orders");
            assertThat(projectsNamed(name)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
        }

        @Test
        @DisplayName("should answer 400 when the file breaks a rule of the project")
        void shouldRejectAFileThatBreaksAProjectRule() {
            MvcTestResult repeatedRoute = importFile(file(uniqueName("Repeated"), 1, """
                    [{"name": "List orders", "httpMethod": "GET", "path": "/orders"},
                     {"name": "Orders again", "httpMethod": "GET", "path": "orders/"}]
                    """, "[]"));
            MvcTestResult tooManyRoles = importFile(file(uniqueName("Too many"), 1, "[]", """
                    [{"name": "Admin", "grants": []}, {"name": "Viewer", "grants": []}]
                    """));

            assertThat(repeatedRoute).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(repeatedRoute).bodyJson().extractingPath("$.message").asString().contains("already exists");
            assertThat(tooManyRoles).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(tooManyRoles).bodyJson().extractingPath("$.message").asString().contains("limit");
        }

        @Test
        @DisplayName("should answer 413 to a body over the limit, before reading it")
        void shouldRejectABodyOverTheLimit() {
            String overOneMegabyte = "{\"padding\": \"" + "x".repeat(1024 * 1024) + "\"}";

            MvcTestResult result = importFile(overOneMegabyte);

            assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
            assertThat(result).bodyJson().extractingPath("$.message").asString().contains("limit");
        }

        @Test
        @DisplayName("should answer 411 to a body without Content-Length, whose size is unknown")
        void shouldRequireTheContentLength() {
            MvcTestResult result = mvc.post().with(token()).uri("/projects/import")
                    .contentType(MediaType.APPLICATION_JSON)
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.LENGTH_REQUIRED);
        }
    }
}
