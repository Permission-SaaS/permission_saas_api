package com.saas.permissions.shared.infrastructure;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfigurationSource;

import com.saas.permissions.shared.api.SecurityErrorHandler;

import jakarta.servlet.DispatcherType;

/**
 * Two filter chains, each with its own way of logging in. Spring asks them in {@link Order} and the first whose
 * {@code securityMatcher} matches the path handles the request; the other one never sees it.
 * <ol>
 * <li>{@link #swaggerChain}: only the Swagger UI and the OpenAPI document, with HTTP Basic and a fixed in-memory
 * user.</li>
 * <li>{@link #apiChain}: everything else, with the JWT as a Bearer token (OAuth2 resource server).</li>
 * </ol>
 * Keeping them apart means the Swagger user and password never open the API itself.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] SWAGGER_PATHS = {
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html"
    };

    /** Endpoints that authenticate with something other than the access token: the password or the refresh cookie. */
    private static final String[] CREDENTIAL_ENDPOINTS = {
            "/auth/login",
            "/auth/refresh",
            "/auth/logout"
    };

    @Bean
    @Order(1)
    public SecurityFilterChain swaggerChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher(SWAGGER_PATHS)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults());

        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain apiChain(HttpSecurity http, CorsConfigurationSource corsConfigurationSource,
            SecurityErrorHandler securityErrorHandler) throws Exception {
        http
                // The API keeps no session and reads the access token from a header, which a forged cross-site
                // request cannot add; the refresh cookie is SameSite=Strict.
                .csrf(csrf -> csrf.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/clients/register").permitAll()
                        .requestMatchers(HttpMethod.POST, CREDENTIAL_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.GET, "/plans", "/plans/{planId}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/ping", "/actuator/health").permitAll()
                        // Called system to system; the use case checks the ApiKey sent in the body.
                        .requestMatchers(HttpMethod.POST, "/validate-permission").permitAll()
                        // An error forwarded to /error keeps its real status instead of turning into a 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .bearerTokenResolver(bearerTokenResolver())
                        .jwt(Customizer.withDefaults())
                        // The public /.well-known/oauth-protected-resource document claims by default that tokens
                        // are bound to a TLS client certificate; ours are plain Bearer tokens.
                        .protectedResourceMetadata(metadata -> metadata.protectedResourceMetadataCustomizer(
                                builder -> builder.tlsClientCertificateBoundAccessTokens(false)))
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler))
                // The resource server answers a bad token; these answer a missing token or a forbidden request.
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler));

        return http.build();
    }

    /**
     * Ignores the {@code Authorization} header on the credential endpoints. The resource server filter checks any
     * Bearer token it finds before the {@code permitAll()} rules are read, so an expired access token sent along with a
     * refresh request would get a 401 and the refresh would never run.
     */
    private static BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver defaultResolver = new DefaultBearerTokenResolver();
        RequestMatcher credentialEndpoints = credentialEndpointsMatcher();
        return request -> credentialEndpoints.matches(request) ? null : defaultResolver.resolve(request);
    }

    private static RequestMatcher credentialEndpointsMatcher() {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> matchers = Arrays.stream(CREDENTIAL_ENDPOINTS)
                .<RequestMatcher>map(path -> paths.matcher(HttpMethod.POST, path))
                .toList();
        return new OrRequestMatcher(matchers);
    }

    @Bean
    public UserDetailsService swaggerUserDetailsService(
            PasswordEncoder passwordEncoder,
            @Value("${app.swagger.username}") String username,
            @Value("${app.swagger.password}") String password) {
        return new InMemoryUserDetailsManager(
                User.withUsername(username)
                        .password(passwordEncoder.encode(password))
                        .roles("SWAGGER")
                        .build());
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
