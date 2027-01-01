package com.reference.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the {@link Clock} used for token issuance and validation. Keeping it in its own
 * configuration class avoids a bean cycle between {@code SecurityConfig} and {@code JwtUtils}.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
