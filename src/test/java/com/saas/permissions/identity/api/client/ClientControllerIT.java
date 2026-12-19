package com.saas.permissions.identity.api.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.UUID;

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

import com.jayway.jsonpath.JsonPath;
import com.saas.permissions.TestcontainersConfiguration;

/**
 * {@code /clients} over HTTP: only the sign-up is left.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("Clients API (IT)")
class ClientControllerIT {

    @Autowired
    private MockMvcTester mvc;

    @Test
    @DisplayName("should not let a logged-in client list the clients or read another one by id")
    void shouldNotExposeOtherClients() throws Exception {
        // ARRANGE: a client signs up, and someone else is logged in
        MvcTestResult registered = mvc.post().uri("/clients/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Private", "email": "private-%s@email.com", "rawPassword": "password123"}
                        """.formatted(UUID.randomUUID()))
                .exchange();
        assertThat(registered).hasStatus(HttpStatus.CREATED);
        String id = JsonPath.read(registered.getResponse().getContentAsString(), "$.id");
        var someoneElse = jwt().jwt(token -> token.subject(UUID.randomUUID().toString()));

        // ACT + ASSERT
        assertThat(mvc.get().with(someoneElse).uri("/clients")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().with(someoneElse).uri("/clients/{id}", id)).hasStatus(HttpStatus.NOT_FOUND);
    }
}
