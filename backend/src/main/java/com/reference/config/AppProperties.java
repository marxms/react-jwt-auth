package com.reference.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Application configuration bound from {@code app.*} in {@code application.yml}; every key is
 * overridable through the environment variables documented in README.md.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Seed seed) {

    public AppProperties {
        if (jwt == null) {
            jwt = new Jwt(null, "react-jwt-auth", Duration.ofMinutes(15), Duration.ofDays(7));
        }
        if (cors == null) {
            cors = new Cors(List.of("http://localhost:5173"));
        }
        if (seed == null) {
            seed = new Seed(false, "");
        }
    }

    public record Jwt(String secret, String issuer, Duration accessTokenTtl, Duration refreshTokenTtl) {
        public Jwt {
            if (issuer == null || issuer.isBlank()) {
                issuer = "react-jwt-auth";
            }
            if (accessTokenTtl == null) {
                accessTokenTtl = Duration.ofMinutes(15);
            }
            if (refreshTokenTtl == null) {
                refreshTokenTtl = Duration.ofDays(7);
            }
        }
    }

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            if (allowedOrigins == null || allowedOrigins.isEmpty()) {
                allowedOrigins = List.of("http://localhost:5173");
            }
        }
    }

    public record Seed(boolean enabled, String password) {
        public Seed {
            if (password == null) {
                password = "";
            }
        }
    }
}
