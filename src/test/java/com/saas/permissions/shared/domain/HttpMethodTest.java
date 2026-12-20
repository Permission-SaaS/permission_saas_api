package com.saas.permissions.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("HttpMethod")
class HttpMethodTest {

    @Test
    @DisplayName("should keep PATTERN in step with the values, in any case")
    void patternShouldAcceptExactlyTheValues() {
        Arrays.stream(HttpMethod.values()).forEach(method -> {
            assertThat(method.name()).matches(HttpMethod.PATTERN);
            assertThat(method.name().toLowerCase()).matches(HttpMethod.PATTERN);
        });

        assertThat("HEAD").doesNotMatch(HttpMethod.PATTERN);
        assertThat("GETS").doesNotMatch(HttpMethod.PATTERN);
    }

    @Test
    @DisplayName("should parse a method in any case and with spaces around it")
    void shouldParseIgnoringCaseAndSpaces() {
        assertThat(HttpMethod.parse(" patch ")).contains(HttpMethod.PATCH);
    }

    @Test
    @DisplayName("should parse nothing from a method that is none of the five, or from null")
    void shouldParseNothingFromAnUnknownMethod() {
        assertThat(HttpMethod.parse("OPTIONS")).isEmpty();
        assertThat(HttpMethod.parse(null)).isEmpty();
    }
}
