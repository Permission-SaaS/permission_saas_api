package com.saas.permissions.permission.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.saas.permissions.permission.domain.ApiKeyValidationHandler;
import com.saas.permissions.permission.domain.RoleRouteValidationHandler;
import com.saas.permissions.permission.domain.TokenValidationHandler;
import com.saas.permissions.permission.domain.dto.DenialReason;
import com.saas.permissions.permission.domain.dto.PermissionCheckRequest;
import com.saas.permissions.permission.domain.dto.PermissionCheckResult;
import com.saas.permissions.permission.domain.event.PermissionValidatedEvent;

/**
 * The whole chain with the real handlers, linked by the use case as in production. Only the ports to the other
 * modules are fakes: the key owners and the project owners are maps, and the route check answers what each test
 * sets and counts its calls, to prove the chain stops at the first denial.
 */
@DisplayName("ValidatePermissionUseCase with the real chain")
class ValidatePermissionUseCaseTest {

    private static final String KEY_OF_OWNER = "key-of-owner";
    private static final String KEY_OF_OTHER_CLIENT = "key-of-other-client";

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID OTHER_CLIENT = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();

    private final Map<String, UUID> keyOwners = Map.of(KEY_OF_OWNER, OWNER, KEY_OF_OTHER_CLIENT, OTHER_CLIENT);
    private final Map<UUID, UUID> projectOwners = Map.of(PROJECT, OWNER);

    private final List<Object> publishedEvents = new ArrayList<>();
    private PermissionCheckResult routeCheckAnswer;
    private int routeChecks;

    private ValidatePermissionUseCase validatePermission;

    @BeforeEach
    void setUp() {
        routeCheckAnswer = PermissionCheckResult.allow();
        routeChecks = 0;

        var apiKeyHandler = new ApiKeyValidationHandler(
                apiKey -> Optional.ofNullable(keyOwners.get(apiKey)),
                (projectId, clientId) -> clientId.equals(projectOwners.get(projectId)));
        var roleRouteHandler = new RoleRouteValidationHandler((projectId, role, httpMethod, path) -> {
            routeChecks++;
            return routeCheckAnswer;
        });

        validatePermission = new ValidatePermissionUseCase(
                apiKeyHandler, new TokenValidationHandler(), roleRouteHandler, publishedEvents::add);
    }

    private static PermissionCheckRequest request(String apiKey, UUID projectId) {
        return new PermissionCheckRequest(apiKey, projectId, "ADMIN", "GET", "/users");
    }

    @Test
    @DisplayName("should grant when the key's owner owns the project and the role reaches the route")
    void shouldGrantWhenEveryHandlerAllows() {
        PermissionCheckResult result = validatePermission.execute(request(KEY_OF_OWNER, PROJECT));

        assertThat(result).isEqualTo(PermissionCheckResult.allow());
        assertThat(routeChecks).isEqualTo(1);
    }

    @Test
    @DisplayName("should deny an unknown or inactive key without checking the route")
    void shouldDenyAnUnknownKey() {
        PermissionCheckResult result = validatePermission.execute(request("unknown-key", PROJECT));

        assertThat(result).isEqualTo(PermissionCheckResult.deny(DenialReason.INVALID_API_KEY));
        assertThat(routeChecks).isZero();
    }

    @Test
    @DisplayName("should deny another client's key as if the project did not exist (A08)")
    void shouldDenyTheKeyOfAnotherClient() {
        PermissionCheckResult result = validatePermission.execute(request(KEY_OF_OTHER_CLIENT, PROJECT));

        assertThat(result).isEqualTo(PermissionCheckResult.deny(DenialReason.PROJECT_NOT_FOUND));
        assertThat(routeChecks).isZero();
    }

    @Test
    @DisplayName("should deny a project nobody owns with the same reason")
    void shouldDenyAMissingProject() {
        PermissionCheckResult result = validatePermission.execute(request(KEY_OF_OWNER, UUID.randomUUID()));

        assertThat(result).isEqualTo(PermissionCheckResult.deny(DenialReason.PROJECT_NOT_FOUND));
        assertThat(routeChecks).isZero();
    }

    @Test
    @DisplayName("should return the reason of the route check when it denies")
    void shouldReturnTheRouteDenial() {
        routeCheckAnswer = PermissionCheckResult.deny(DenialReason.ROLE_HAS_NO_GRANT);

        PermissionCheckResult result = validatePermission.execute(request(KEY_OF_OWNER, PROJECT));

        assertThat(result).isEqualTo(routeCheckAnswer);
    }

    @Test
    @DisplayName("should publish one event per validation, denied ones included")
    void shouldPublishAnEventPerValidation() {
        validatePermission.execute(request(KEY_OF_OWNER, PROJECT));
        validatePermission.execute(request("unknown-key", PROJECT));

        assertThat(publishedEvents)
                .hasSize(2)
                .allSatisfy(event -> assertThat(event).isInstanceOf(PermissionValidatedEvent.class));
        var denied = (PermissionValidatedEvent) publishedEvents.get(1);
        assertThat(denied.projectId()).isEqualTo(PROJECT);
        assertThat(denied.granted()).isFalse();
        assertThat(denied.reason()).isEqualTo(DenialReason.INVALID_API_KEY.text());
    }
}
