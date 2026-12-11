package com.saas.permissions.shared.infrastructure;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The {@code app.cors.*} properties: the origins allowed to call the API from a browser. Each environment lists its
 * own (the Vite dev server, the nginx container, later the deployed front).
 *
 * <p>
 * The list is required even though the front reaches the API through a proxy: the proxy forwards the browser's
 * {@code Origin} header but changes the {@code Host}, so Spring sees a cross-origin request and rejects a POST from an
 * origin that is not listed.
 *
 * @param allowedOrigins exact origins (scheme, host and port); never {@code *}, because credentials are allowed
 */
@ConfigurationProperties("app.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        if (allowedOrigins == null || allowedOrigins.isEmpty()) {
            throw new IllegalArgumentException("app.cors.allowed-origins needs at least one origin");
        }
        if (allowedOrigins.contains("*")) {
            throw new IllegalArgumentException("app.cors.allowed-origins cannot be * when credentials are allowed");
        }
        allowedOrigins = List.copyOf(allowedOrigins);
    }
}
