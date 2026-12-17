package com.saas.permissions.identity.api.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.saas.permissions.identity.application.auth.IssuedRefreshToken;

/** Builds the cookie that carries the refresh token, and the one that deletes it. */
@Component
public class RefreshTokenCookies {

    static final String NAME = "refresh_token";

    private final String path;
    private final Clock clock;

    /**
     * @param path the path the browser sees. The front calls {@code /api/auth/...} and the proxy (Vite in dev, nginx
     *             in Docker) strips {@code /api}, so the API answers {@code /auth/...} but the cookie needs
     *             {@code /api/auth}
     */
    public RefreshTokenCookies(@Value("${app.auth.refresh-cookie-path}") String path, Clock clock) {
        this.path = path;
        this.clock = clock;
    }

    /** The cookie for a refresh token just issued: the browser drops it when the token expires. */
    public ResponseCookie issue(IssuedRefreshToken token) {
        Duration maxAge = Duration.between(OffsetDateTime.now(clock), token.expiresAt());
        return base(token.value()).maxAge(maxAge).build();
    }

    /** An empty cookie with {@code Max-Age=0}, which makes the browser delete the one it has. */
    public ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                // JavaScript cannot read it, so a script injected into the page (XSS) cannot steal it.
                .httpOnly(true)
                // Sent only over HTTPS. Browsers treat localhost as secure, so it works in development.
                .secure(true)
                // Left out of any request another site starts (CSRF).
                .sameSite("Strict")
                // Sent only to the auth endpoints, not on every request.
                .path(path);
    }
}
