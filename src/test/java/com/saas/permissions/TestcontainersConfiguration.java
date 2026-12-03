package com.saas.permissions;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Starts a real PostgreSQL for the integration tests, the same image Docker Compose runs.
 *
 * <p>
 * {@code @ServiceConnection} points the datasource at the container, so the tests run the real
 * Flyway migrations with {@code ddl-auto: validate}, exactly as production does. Spring caches the
 * context between test classes, so each distinct context starts one container. Requires Docker.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:16");
    }
}
