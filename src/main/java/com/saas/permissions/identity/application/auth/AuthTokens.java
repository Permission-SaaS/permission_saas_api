package com.saas.permissions.identity.application.auth;

import com.saas.permissions.identity.domain.auth.AccessToken;

/**
 * What the login and the refresh hand back: the access token goes in the response body, the refresh token in the
 * cookie.
 */
public record AuthTokens(AccessToken accessToken, IssuedRefreshToken refreshToken) {
}
