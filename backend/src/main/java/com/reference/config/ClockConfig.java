package com.reference.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the {@link Clock} used for issuing/validating access tokens and for
 * computing refresh token expiry. Tests replace it with a mutable Clock marked
 * {@code @Primary}, which is why {@link Clock} is always injected by type.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
