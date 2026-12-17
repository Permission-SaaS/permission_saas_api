package com.saas.permissions.identity.domain.auth;

import java.util.UUID;

/**
 * Issues the access token of a client. The {@code sub} claim is the client's id: it is what
 * {@code jwt.getSubject()} returns in a controller.
 */
public interface AccessTokenIssuer {

    AccessToken issue(UUID clientId);
}
