package com.saas.permissions;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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

import com.jayway.jsonpath.JsonPath;

/**
 * The API's security end to end: clients registered and signed in through the API, with tokens signed by the real
 * {@code JwtEncoder} and checked by the real {@code JwtDecoder}.
 *
 * <p>
 * Every test aims at a project of client A, which A itself can read, and tries another way in. Unlike
 * {@code ProjectControllerIT}, whose {@code jwt()} puts an unsigned token straight into the security context, these
 * requests carry the {@code Authorization} header and go through the resource server filter, so the signature check is
 * part of what is tested.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("API security (IT)")
class SecurityIT {

    private static final String PASSWORD = "password123";

    @Autowired
    private MockMvcTester mvc;

    private SignedInClient clientA;
    private String projectOfA;

    /** A client registered and signed in through the API: its id and its access token. */
    private record SignedInClient(String id, String accessToken) {
    }

    @BeforeEach
    void createAProjectOfClientA() throws Exception {
        clientA = signUpAndSignIn("Client A");
        projectOfA = createProject(clientA.accessToken());

        // The owner gets in: what the tests refuse is the way in, not the project.
        assertThat(getProject(projectOfA, clientA.accessToken())).hasStatus(HttpStatus.OK);
    }

    private SignedInClient signUpAndSignIn(String name) throws Exception {
        String email = "security-" + UUID.randomUUID() + "@email.com";
        MvcTestResult registered = mvc.post().uri("/clients/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s", "email": "%s", "rawPassword": "%s"}
                        """.formatted(name, email, PASSWORD))
                .exchange();
        assertThat(registered).hasStatus(HttpStatus.CREATED);

        MvcTestResult signedIn = mvc.post().uri("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, PASSWORD))
                .exchange();
        assertThat(signedIn).hasStatus(HttpStatus.OK);

        return new SignedInClient(
                JsonPath.read(registered.getResponse().getContentAsString(), "$.id"),
                JsonPath.read(signedIn.getResponse().getContentAsString(), "$.accessToken"));
    }

    private String createProject(String accessToken) throws Exception {
        MvcTestResult result = mvc.post().uri("/projects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Secret project %s", "maxRoles": 5}
                        """.formatted(UUID.randomUUID()))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private MvcTestResult getProject(String projectId, String accessToken) {
        return mvc.get().uri("/projects/{id}", projectId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .exchange();
    }

    /**
     * Rewrites the {@code sub} of a signed token and keeps its signature, as someone who can read a JWT (its payload is
     * only Base64, not encrypted) but does not know the secret would do.
     */
    private static String withSubject(String accessToken, String subject) {
        String[] parts = accessToken.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String forgedPayload = JsonPath.parse(payload).set("$.sub", subject).jsonString();
        String encodedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(forgedPayload.getBytes(StandardCharsets.UTF_8));
        return parts[0] + "." + encodedPayload + "." + parts[2];
    }

    @Test
    @DisplayName("should answer 401 to a request without a token")
    void shouldRefuseARequestWithoutToken() {
        MvcTestResult result = mvc.get().uri("/projects/{id}", projectOfA).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
        assertThat(result).bodyJson().extractingPath("$.message").isEqualTo("Authentication required");
    }

    @Test
    @DisplayName("should answer 401 to a token whose subject was changed after it was signed")
    void shouldRefuseATamperedToken() throws Exception {
        SignedInClient clientB = signUpAndSignIn("Client B");
        String forged = withSubject(clientB.accessToken(), clientA.id());

        MvcTestResult result = getProject(projectOfA, forged);

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("error=\"invalid_token\"");
        assertThat(result).bodyJson().extractingPath("$.message").isEqualTo("Invalid or expired token");
    }

    @Test
    @DisplayName("should answer 404 when client B asks for client A's project")
    void shouldHideClientAsProjectFromClientB() throws Exception {
        SignedInClient clientB = signUpAndSignIn("Client B");

        MvcTestResult result = getProject(projectOfA, clientB.accessToken());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result).bodyJson().extractingPath("$.message").isEqualTo("Project not found: " + projectOfA);
    }

    @Nested
    @DisplayName("project export and import")
    class ExportAndImport {

        private MvcTestResult export(String accessToken) {
            return mvc.get().uri("/projects/{id}/export", projectOfA)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .exchange();
        }

        @Test
        @DisplayName("should export only to the owner: 401 without a token or with a tampered one, 404 to client B")
        void shouldExportOnlyToTheOwner() throws Exception {
            SignedInClient clientB = signUpAndSignIn("Client B");

            assertThat(export(clientA.accessToken())).hasStatusOk();

            assertThat(mvc.get().uri("/projects/{id}/export", projectOfA)).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(export(withSubject(clientB.accessToken(), clientA.id()))).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(export(clientB.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        }

        @Test
        @DisplayName("should answer 401 to an import without a token, before even looking at the file")
        void shouldRefuseAnImportWithoutToken() {
            MvcTestResult result = mvc.post().uri("/projects/import")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"padding\": \"" + "x".repeat(2 * 1024 * 1024) + "\"}")
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }
}
