package com.saas.permissions.shared.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.saas.permissions.TestcontainersConfiguration;

/**
 * CORS through the real security filter chain. The test profile allows only {@code http://localhost:5173}; MockMvc
 * serves on {@code localhost:80}, so a request with that {@code Origin} is cross-origin, as the Vite dev server's.
 *
 * <p>
 * The browser enforces CORS from the response headers, but Spring also refuses a cross-origin request from an
 * origin that is not listed: the last test sends one straight to the login, as a script that ignores CORS would.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("CORS (IT)")
class CorsConfigIT {

    private static final String ALLOWED_ORIGIN = "http://localhost:5173";
    private static final String OTHER_ORIGIN = "https://evil.example";

    @Autowired
    private MockMvcTester mvc;

    /** The preflight a browser sends before a POST with a JSON body to the login. */
    private MvcTestResult preflight(String origin, String requestHeaders) {
        return mvc.options().uri("/auth/login")
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, requestHeaders)
                .exchange();
    }

    @Test
    @DisplayName("should answer the preflight of an allowed origin, with credentials")
    void shouldAllowTheListedOrigin() {
        MvcTestResult result = preflight(ALLOWED_ORIGIN, "content-type");

        assertThat(result).hasStatusOk();
        MockHttpServletResponse response = result.getResponse();
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEqualTo(ALLOWED_ORIGIN);
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS)).isEqualTo("true");
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS)).contains("POST");
    }

    @Test
    @DisplayName("should refuse the preflight of an origin that is not listed")
    void shouldRefuseAnotherOrigin() {
        MvcTestResult result = preflight(OTHER_ORIGIN, "content-type");

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
    }

    @Test
    @DisplayName("should refuse a header the API does not allow, even from the listed origin")
    void shouldRefuseAnUnlistedHeader() {
        assertThat(preflight(ALLOWED_ORIGIN, "x-api-key")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("should expose the Location header to the listed origin")
    void shouldExposeTheLocationHeader() {
        MvcTestResult result = mvc.get().uri("/ping").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN).exchange();

        assertThat(result).hasStatusOk();
        MockHttpServletResponse response = result.getResponse();
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEqualTo(ALLOWED_ORIGIN);
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS)).contains(HttpHeaders.LOCATION);
    }

    @Test
    @DisplayName("should refuse a login sent straight from an origin that is not listed")
    void shouldRefuseTheRequestItselfFromAnotherOrigin() throws Exception {
        MvcTestResult result = mvc.post().uri("/auth/login")
                .header(HttpHeaders.ORIGIN, OTHER_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "someone@email.com", "password": "password123"}
                        """)
                .exchange();

        // 403 from the CORS filter, not the 401 of a wrong password: the login never ran.
        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result.getResponse().getContentAsString()).isEqualTo("Invalid CORS request");
    }
}
