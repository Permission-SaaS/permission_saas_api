package com.saas.permissions.identity.api.auth.dto;

/**
 * The body of the login and refresh responses. The refresh token never comes here: it goes in the cookie.
 *
 * @param accessToken the JWT to send as {@code Authorization: Bearer}
 * @param tokenType   always {@code Bearer}
 * @param expiresIn   how many seconds the access token is valid for
 */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
