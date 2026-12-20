package com.saas.permissions.shared.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The HTTP methods a route can have. It is the only list of them: the request validation, the route rules, the CSV
 * import and the permission check all read it from here.
 *
 * <p>
 * Not Spring's {@code org.springframework.http.HttpMethod}, which also has HEAD, OPTIONS and TRACE.
 */
public enum HttpMethod {

    GET, POST, PUT, PATCH, DELETE;

    /**
     * The same five methods, in any case, as a regular expression for {@code @Pattern} on a request field: an
     * annotation takes only constants, not {@link #values()}. {@code HttpMethodTest} keeps the two in step.
     */
    public static final String PATTERN = "(?i)GET|POST|PUT|PATCH|DELETE";

    public static final String INVALID_MESSAGE = "must be one of GET, POST, PUT, PATCH or DELETE";

    /** The method {@code value} names, in any case and with spaces around it; empty when it names none of the five. */
    public static Optional<HttpMethod> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }

        String name = value.strip().toUpperCase(Locale.ROOT);

        return Arrays.stream(values())
                .filter(method -> method.name().equals(name))
                .findFirst();
    }
}
