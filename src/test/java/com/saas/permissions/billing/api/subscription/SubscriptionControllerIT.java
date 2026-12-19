package com.saas.permissions.billing.api.subscription;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;
import com.saas.permissions.TestcontainersConfiguration;
import com.saas.permissions.billing.domain.subscription.SubscriptionRepository;
import com.saas.permissions.billing.domain.subscription.SubscriptionStatus;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;

/**
 * {@code POST /subscriptions} over HTTP, down to a real PostgreSQL. The payment gateway is the simulated one, which
 * always approves. The token is the test {@code jwt()}, whose {@code sub} is a client saved by the test, since the use
 * case checks that the client exists.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("Subscriptions API (IT)")
class SubscriptionControllerIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    private static RequestPostProcessor tokenOf(UUID client) {
        return jwt().jwt(token -> token.subject(client.toString()));
    }

    private UUID saveClient() {
        return clientRepository.save(Client.builder()
                .name("Subscriber")
                .email("subscriber-" + UUID.randomUUID() + "@email.com")
                .provider(AuthProvider.local)
                .build()).getId();
    }

    private String createPlan(UUID client) throws Exception {
        MvcTestResult result = mvc.post().with(tokenOf(client)).uri("/plans")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Plan %s", "maxProjects": 3, "maxUsersPerProject": 10, "price": 49.90}
                        """.formatted(UUID.randomUUID()))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private MvcTestResult subscribe(UUID client, String json) {
        return mvc.post().with(tokenOf(client)).uri("/subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    @Test
    @DisplayName("should subscribe the logged-in client and ignore a clientId sent in the body")
    void shouldSubscribeTheClientFromTheToken() throws Exception {
        // ARRANGE
        UUID client = saveClient();
        UUID someoneElse = saveClient();
        String planId = createPlan(client);

        // ACT
        MvcTestResult result = subscribe(client, """
                {"clientId": "%s", "planId": "%s"}
                """.formatted(someoneElse, planId));

        // ASSERT
        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("active");
        assertThat(result).bodyJson().extractingPath("$.apiKey").asString().isNotBlank();
        assertThat(subscriptionRepository.findByClientIdAndStatus(client, SubscriptionStatus.active)).isPresent();
        assertThat(subscriptionRepository.findByClientIdAndStatus(someoneElse, SubscriptionStatus.active)).isEmpty();
    }

    @Test
    @DisplayName("should answer 404 when the client of the token no longer exists")
    void shouldRefuseAClientThatNoLongerExists() throws Exception {
        // ARRANGE
        String planId = createPlan(saveClient());

        // ACT
        MvcTestResult result = subscribe(UUID.randomUUID(), """
                {"planId": "%s"}
                """.formatted(planId));

        // ASSERT
        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result).bodyJson().extractingPath("$.message").isEqualTo("Client not found");
    }

    @Test
    @DisplayName("should return 400 when the plan is missing")
    void shouldRequireThePlan() {
        assertThat(subscribe(saveClient(), "{}")).hasStatus(HttpStatus.BAD_REQUEST);
    }
}
