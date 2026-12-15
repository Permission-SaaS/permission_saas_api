package com.saas.permissions.shared.infrastructure;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The single source of "now" for code that compares times (token expiry, login lockout). Asking a {@link Clock} for
 * the time, instead of calling {@code OffsetDateTime.now()}, lets a test fix the time or move it forward.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
