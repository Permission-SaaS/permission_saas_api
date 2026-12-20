package com.saas.permissions.project.domain.route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.saas.permissions.project.domain.route.exception.InvalidRouteDataException;
import com.saas.permissions.shared.domain.HttpMethod;

@DisplayName("Route")
class RouteTest {

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("should trim the fields, parse the method and normalize the path")
        void shouldNormalizeTheFields() {
            Route route = Route.create(" List orders ", "get", " orders/{id}// ", "   ");

            assertThat(route.getName()).isEqualTo("List orders");
            assertThat(route.getHttpMethod()).isEqualTo(HttpMethod.GET);
            assertThat(route.getPath()).isEqualTo("/orders/{id}");
            assertThat(route.getDescription()).isNull();
        }

        @Test
        @DisplayName("should keep the root path as a single slash")
        void shouldKeepTheRootPath() {
            assertThat(Route.create("Home", "GET", "/", null).getPath()).isEqualTo("/");
        }

        @Test
        @DisplayName("should reject a method that is none of the five")
        void shouldRejectAnUnknownMethod() {
            assertThatThrownBy(() -> Route.create("Options", "OPTIONS", "/orders", null))
                    .isInstanceOf(InvalidRouteDataException.class)
                    .hasMessageContaining("httpMethod");
        }

        @Test
        @DisplayName("should reject a blank name or path")
        void shouldRejectBlankFields() {
            assertThatThrownBy(() -> Route.create(" ", "GET", "/orders", null))
                    .isInstanceOf(InvalidRouteDataException.class)
                    .hasMessageContaining("name");
            assertThatThrownBy(() -> Route.create("Orders", "GET", null, null))
                    .isInstanceOf(InvalidRouteDataException.class)
                    .hasMessageContaining("path");
        }

        @Test
        @DisplayName("should reject a field longer than its column")
        void shouldRejectTooLongFields() {
            String path = "/" + "p".repeat(Route.PATH_MAX_LENGTH);

            assertThatThrownBy(() -> Route.create("N".repeat(Route.NAME_MAX_LENGTH + 1), "GET", "/orders", null))
                    .isInstanceOf(InvalidRouteDataException.class)
                    .hasMessageContaining("name");
            assertThatThrownBy(() -> Route.create("Orders", "GET", path, null))
                    .isInstanceOf(InvalidRouteDataException.class)
                    .hasMessageContaining("path");
            assertThatThrownBy(() -> Route.create("Orders", "GET", "/orders", "d".repeat(256)))
                    .isInstanceOf(InvalidRouteDataException.class)
                    .hasMessageContaining("description");
        }
    }

    @Nested
    @DisplayName("matches")
    class Matches {

        private final Route orders = Route.create("List orders", "GET", "/Orders", null);

        @Test
        @DisplayName("should match the same method and path, ignoring case and the slashes at the ends")
        void shouldMatchTheSameRoute() {
            assertThat(orders.matches(HttpMethod.GET, "orders/")).isTrue();
            assertThat(orders.matches(HttpMethod.GET, "/ORDERS")).isTrue();
        }

        @Test
        @DisplayName("should not match another method or another path")
        void shouldNotMatchAnotherRoute() {
            assertThat(orders.matches(HttpMethod.POST, "/orders")).isFalse();
            assertThat(orders.matches(HttpMethod.GET, "/orders/1")).isFalse();
            assertThat(orders.matches(null, "/orders")).isFalse();
            assertThat(orders.matches(HttpMethod.GET, null)).isFalse();
        }
    }
}
