package com.saas.permissions.shared.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import io.swagger.v3.oas.annotations.Parameter;

/**
 * The id of the logged-in client, read from the {@code sub} claim of the access token. The issuer writes the client's
 * id there, and the signature proves the token came from this API, so the id can be trusted.
 *
 * <p>
 * Put it on a controller parameter, {@code @CurrentClientId UUID clientId}, and only on routes that require the token
 * (see {@code SecurityConfig}): a public route has no token to read. Never take the client from the body or the URL
 * instead, where anyone can write another client's id.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@AuthenticationPrincipal(expression = "T(java.util.UUID).fromString(subject)")
@Parameter(hidden = true)
public @interface CurrentClientId {
}
