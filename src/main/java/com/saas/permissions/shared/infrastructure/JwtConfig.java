package com.saas.permissions.shared.infrastructure;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Both ends of the JWT, both with HS256 and the same secret: the {@link JwtEncoder} signs the access token on login
 * and on refresh; the {@link JwtDecoder} verifies the signature and the expiry ({@code exp}) on every request. The
 * decoder is what the resource server filter ({@code BearerTokenAuthenticationFilter}) uses once the
 * {@code SecurityConfig} turns on {@code oauth2ResourceServer().jwt()}.
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    private static final MacAlgorithm ALGORITHM = MacAlgorithm.HS256;

    @Bean
    public JwtEncoder jwtEncoder(JwtProperties properties) {
        return NimbusJwtEncoder.withSecretKey(secretKey(properties)).algorithm(ALGORITHM).build();
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtProperties properties) {
        // Pinning the algorithm rejects a token signed with any other algorithm.
        return NimbusJwtDecoder.withSecretKey(secretKey(properties)).macAlgorithm(ALGORITHM).build();
    }

    private static SecretKey secretKey(JwtProperties properties) {
        return new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), ALGORITHM.getName());
    }
}
