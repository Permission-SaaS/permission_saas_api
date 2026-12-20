package com.saas.permissions.shared.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The rules that stop the API from starting with a CORS list that would let any page in. */
@DisplayName("CorsProperties")
class CorsPropertiesTest {

    @Test
    @DisplayName("should refuse a missing or empty list of origins")
    void shouldRefuseNoOrigins() {
        assertThatThrownBy(() -> new CorsProperties(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CorsProperties(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse * because credentials are allowed")
    void shouldRefuseTheWildcard() {
        assertThatThrownBy(() -> new CorsProperties(List.of("http://localhost:5173", "*")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be *");
    }

    @Test
    @DisplayName("should keep its own copy of the list")
    void shouldCopyTheList() {
        List<String> origins = new ArrayList<>(List.of("http://localhost:5173"));
        CorsProperties properties = new CorsProperties(origins);

        origins.add("https://evil.example");

        assertThat(properties.allowedOrigins()).containsExactly("http://localhost:5173");
    }
}
