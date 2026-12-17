package com.saas.permissions.identity.infrastructure.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import com.saas.permissions.identity.domain.auth.AccessToken;
import com.saas.permissions.identity.domain.auth.AccessTokenIssuer;

/**
 * Signs the access token with the {@link JwtEncoder} of {@code JwtConfig}, which already holds the secret and HS256:
 * the header ({@code alg}, {@code typ}) comes from it, and this class only fills in the claims.
 */
@Component
public class JwtAccessTokenIssuer implements AccessTokenIssuer {

    private final JwtEncoder jwtEncoder;
    private final Clock clock;
    private final Duration timeToLive;

    public JwtAccessTokenIssuer(JwtEncoder jwtEncoder, Clock clock,
            @Value("${app.jwt.access-token-ttl}") Duration timeToLive) {
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
        this.timeToLive = timeToLive;
    }

    @Override
    public AccessToken issue(UUID clientId) {
        // A JWT keeps whole seconds; truncating makes the returned times match the token's claims.
        Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(timeToLive);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(clientId.toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        String value = jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();

        return new AccessToken(value, OffsetDateTime.ofInstant(issuedAt, clock.getZone()),
                OffsetDateTime.ofInstant(expiresAt, clock.getZone()));
    }
}
