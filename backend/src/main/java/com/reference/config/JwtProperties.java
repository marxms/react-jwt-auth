package com.reference.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT related configuration, bound from the {@code app.jwt.*} properties
 * (all of them overridable through environment variables, see application.yml).
 */
@Component
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    /** HS256 signing secret; must be at least 32 bytes of UTF-8. */
    private String secret = "";

    /** Value of the {@code iss} claim. */
    private String issuer = "react-jwt-auth";

    /** Access token lifetime, default 15 minutes. */
    private Duration accessTokenTtl = Duration.ofMinutes(15);

    /** Refresh token lifetime, default 7 days. */
    private Duration refreshTokenTtl = Duration.ofDays(7);

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    public void setAccessTokenTtl(Duration accessTokenTtl) {
        this.accessTokenTtl = accessTokenTtl;
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    public void setRefreshTokenTtl(Duration refreshTokenTtl) {
        this.refreshTokenTtl = refreshTokenTtl;
    }
}
