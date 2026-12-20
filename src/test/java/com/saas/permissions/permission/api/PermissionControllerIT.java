package com.saas.permissions.permission.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;

/**
 * {@code POST /validate-permission} over HTTP, down to a real PostgreSQL, with a key and a project made through the
 * API: the client subscribes to get a key, creates a project with a role, a route and a grant. The endpoint takes no
 * token; the key is the only credential, and it opens only its owner's projects (A08).
 *
 * <p>The reasons are compared as literal text, not with {@code DenialReason}: they are the public contract in
 * docs/API.md, and a change to that text has to break this test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("Permission validation API (IT)")
class PermissionControllerIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ClientRepository clientRepository;

    private UUID owner;
    private String ownerKey;
    private String projectId;

    @BeforeEach
    void createAProjectWithAGrant() throws Exception {
        owner = saveClient();
        ownerKey = subscribe(owner);

        projectId = createdId(post(owner, "/projects", """
                {"name": "Store %s", "maxRoles": 3}
                """.formatted(UUID.randomUUID())));
        String roleId = createdId(post(owner, "/projects/%s/roles".formatted(projectId), """
                {"name": "ADMIN"}
                """));
        String routeId = createdId(post(owner, "/projects/%s/routes".formatted(projectId), """
                {"name": "List users", "path": "/users", "httpMethod": "GET"}
                """));
        assertThat(post(owner, "/projects/%s/roles/%s/routes/%s".formatted(projectId, roleId, routeId), ""))
                .hasStatus(HttpStatus.CREATED);
    }

    private static RequestPostProcessor tokenOf(UUID client) {
        return jwt().jwt(token -> token.subject(client.toString()));
    }

    private UUID saveClient() {
        return clientRepository.save(Client.builder()
                .name("Store")
                .email("store-" + UUID.randomUUID() + "@email.com")
                .provider(AuthProvider.local)
                .build()).getId();
    }

    private MvcTestResult post(UUID client, String uri, String json) {
        return mvc.post().with(tokenOf(client)).uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    private static String createdId(MvcTestResult result) throws Exception {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    /** Subscribes the client to a new plan and returns its api key in plain text. */
    private String subscribe(UUID client) throws Exception {
        String planId = createdId(post(client, "/plans", """
                {"name": "Plan %s", "maxProjects": 3, "maxUsersPerProject": 10, "price": 49.90}
                """.formatted(UUID.randomUUID())));
        MvcTestResult result = post(client, "/subscriptions", """
                {"planId": "%s"}
                """.formatted(planId));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.apiKey");
    }

    private MvcTestResult validate(String apiKey, String role) {
        return mvc.post().uri("/validate-permission")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"apiKey": "%s", "projectId": "%s", "role": "%s", "httpMethod": "GET", "route": "/users"}
                        """.formatted(apiKey, projectId, role))
                .exchange();
    }

    @Test
    @DisplayName("should grant the owner's key on a granted route, with no token")
    void shouldGrantTheOwnersKey() {
        assertThat(validate(ownerKey, "ADMIN")).hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.granted", granted -> assertThat(granted).isEqualTo(true))
                .hasPathSatisfying("$.reason", reason -> assertThat(reason).isEqualTo("granted"));
    }

    @Test
    @DisplayName("should deny a role without a grant")
    void shouldDenyARoleWithoutGrant() {
        assertThat(validate(ownerKey, "VIEWER")).hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.granted", granted -> assertThat(granted).isEqualTo(false))
                .hasPathSatisfying("$.reason",
                        reason -> assertThat(reason).isEqualTo("role not registered in the project"));
    }

    @Test
    @DisplayName("should deny another client's key as if the project did not exist (A08)")
    void shouldDenyTheKeyOfAnotherClient() throws Exception {
        String otherKey = subscribe(saveClient());

        assertThat(validate(otherKey, "ADMIN")).hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.granted", granted -> assertThat(granted).isEqualTo(false))
                .hasPathSatisfying("$.reason", reason -> assertThat(reason).isEqualTo("project not found or inactive"));
    }

    @Test
    @DisplayName("should deny an unknown key")
    void shouldDenyAnUnknownKey() {
        assertThat(validate("not-a-key", "ADMIN")).hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.reason", reason -> assertThat(reason).isEqualTo("invalid or inactive api key"));
    }
}
