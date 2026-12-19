package com.saas.permissions.billing.api.subscription.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

/**
 * The plan to subscribe to. The client is not here: it is the logged-in one, from the token.
 */
public record SubscribeToPlanRequest(

        @NotNull UUID planId) {
}
