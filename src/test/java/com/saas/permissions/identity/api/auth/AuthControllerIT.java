package com.saas.permissions.identity.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.mock.web.MockCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;
import com.saas.permissions.TestcontainersConfiguration;
import com.saas.permissions.identity.application.auth.IssueRefreshTokenUseCase;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import com.saas.permissions.identity.domain.client.ClientStatus;

import jakarta.servlet.http.Cookie;

/**
 * The session endpoints over HTTP, with the real JWT encoder and decoder and a real PostgreSQL.
 *
 * <p>
 * The refresh, logout and {@code /auth/me} tests start the session with {@link IssueRefreshTokenUseCase}, as the login
 * does; the login tests register a client through the API and sign in with its password.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("Auth API (IT)")
class AuthControllerIT {

    private static final String COOKIE = "refresh_token";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private IssueRefreshTokenUseCase issueRefreshTokenUseCase;

    private Client client;
    private String refreshToken;

    @BeforeEach
    void startSession() {
        client = clientRepository.save(Client.builder()
                .name("Session owner")
                .email("session-" + UUID.randomUUID() + "@email.com")
                .provider(AuthProvider.local)
                .build());
        refreshToken = issueRefreshTokenUseCase.execute(client.getId()).value();
    }

    private MvcTestResult refresh(String token) {
        return mvc.post().uri("/auth/refresh").cookie(new Cookie(COOKIE, token)).exchange();
    }

    private MvcTestResult logout(String token) {
        return mvc.post().uri("/auth/logout").cookie(new Cookie(COOKIE, token)).exchange();
    }

    private static MockCookie responseCookie(MvcTestResult result) {
        return (MockCookie) result.getResponse().getCookie(COOKIE);
    }

    private static String accessToken(MvcTestResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    @Nested
    @DisplayName("POST /auth/refresh")
    class Refresh {

        @Test
        @DisplayName("should return a new access token and a new refresh cookie")
        void shouldRenewTheSession() {
            MvcTestResult result = refresh(refreshToken);

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
            assertThat(result).bodyJson().extractingPath("$.expiresIn").isEqualTo(900);
            assertThat(result).bodyJson().extractingPath("$.accessToken").asString().isNotBlank();

            MockCookie cookie = responseCookie(result);
            assertThat(cookie.getValue()).isNotBlank().isNotEqualTo(refreshToken);
            assertThat(cookie.isHttpOnly()).isTrue();
            assertThat(cookie.getSecure()).isTrue();
            assertThat(cookie.getSameSite()).isEqualTo("Strict");
            assertThat(cookie.getPath()).isEqualTo("/api/auth");
            // Seven days, give or take the second between issuing the token and building the cookie.
            assertThat(cookie.getMaxAge()).isBetween(7 * 24 * 3600 - 5, 7 * 24 * 3600);
        }

        @Test
        @DisplayName("should refuse the old refresh token and revoke the whole family when it is reused")
        void shouldRevokeTheFamilyOnReuse() {
            String rotated = responseCookie(refresh(refreshToken)).getValue();

            assertThat(refresh(refreshToken)).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(refresh(rotated)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should answer 401 in the ErrorResponse format when the cookie is missing")
        void shouldRefuseWithoutCookie() {
            MvcTestResult result = mvc.post().uri("/auth/refresh").exchange();

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.message").isEqualTo("Invalid or expired refresh token");
        }

        @Test
        @DisplayName("should end the session of a client deactivated after the login")
        void shouldRefuseAnInactiveClient() {
            client.setStatus(ClientStatus.inactive);
            clientRepository.save(client);

            assertThat(refresh(refreshToken)).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }

    @Nested
    @DisplayName("POST /auth/logout")
    class Logout {

        @Test
        @DisplayName("should delete the cookie and make the refresh token useless")
        void shouldEndTheSession() {
            MvcTestResult result = logout(refreshToken);

            assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
            MockCookie cookie = responseCookie(result);
            assertThat(cookie.getValue()).isEmpty();
            assertThat(cookie.getMaxAge()).isZero();
            assertThat(cookie.getPath()).isEqualTo("/api/auth");

            assertThat(refresh(refreshToken)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should answer 204 even without a cookie")
        void shouldAcceptAMissingCookie() {
            assertThat(mvc.post().uri("/auth/logout")).hasStatus(HttpStatus.NO_CONTENT);
        }
    }

    @Nested
    @DisplayName("GET /auth/me")
    class Me {

        @Test
        @DisplayName("should return the client the access token belongs to")
        void shouldReturnTheTokenOwner() throws Exception {
            String accessToken = accessToken(refresh(refreshToken));

            MvcTestResult result = mvc.get().uri("/auth/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.id").isEqualTo(client.getId().toString());
            assertThat(result).bodyJson().extractingPath("$.email").isEqualTo(client.getEmail());
        }

        @Test
        @DisplayName("should answer 401 without an access token")
        void shouldRequireAnAccessToken() {
            assertThat(mvc.get().uri("/auth/me")).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }

    @Nested
    @DisplayName("POST /auth/login")
    class Login {

        private static final String PASSWORD = "password123";

        private String register() {
            String email = "login-" + UUID.randomUUID() + "@email.com";
            assertThat(mvc.post().uri("/clients/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Login owner", "email": "%s", "rawPassword": "%s"}
                            """.formatted(email, PASSWORD)))
                    .hasStatus(HttpStatus.CREATED);
            return email;
        }

        private MvcTestResult login(String email, String password) {
            return mvc.post().uri("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"email": "%s", "password": "%s"}
                            """.formatted(email, password))
                    .exchange();
        }

        @Test
        @DisplayName("should start a session with the right password, whatever the e-mail's case")
        void shouldSignIn() throws Exception {
            String email = register();

            MvcTestResult result = login(email.toUpperCase(), PASSWORD);

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
            assertThat(responseCookie(result).getValue()).isNotBlank();
            assertThat(mvc.get().uri("/auth/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(result)))
                    .bodyJson().extractingPath("$.email").isEqualTo(email);
        }

        @Test
        @DisplayName("should answer the same 401 for a wrong password and an unknown e-mail")
        void shouldNotRevealWhichEmailsExist() {
            String email = register();

            MvcTestResult wrongPassword = login(email, "wrong-password");
            MvcTestResult unknownEmail = login("nobody-" + UUID.randomUUID() + "@email.com", PASSWORD);

            assertThat(wrongPassword).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(unknownEmail).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(wrongPassword).bodyJson().extractingPath("$.message").isEqualTo("Invalid e-mail or password");
            assertThat(unknownEmail).bodyJson().extractingPath("$.message").isEqualTo("Invalid e-mail or password");
        }

        @Test
        @DisplayName("should lock the account after five wrong passwords, even for the right one")
        void shouldLockAfterFiveFailures() {
            String email = register();
            for (int i = 0; i < 5; i++) {
                assertThat(login(email, "wrong-password")).hasStatus(HttpStatus.UNAUTHORIZED);
            }

            assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.LOCKED);
        }

        @Test
        @DisplayName("should refuse an inactive client with the same 401")
        void shouldRefuseAnInactiveClient() {
            String email = register();
            Client registered = clientRepository.findByEmail(email).orElseThrow();
            registered.setStatus(ClientStatus.inactive);
            clientRepository.save(registered);

            assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should answer 400 before reaching the use case when the body is invalid")
        void shouldValidateTheBody() {
            MvcTestResult result = mvc.post().uri("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"email": "not-an-email", "password": ""}
                            """)
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        }
    }
}
