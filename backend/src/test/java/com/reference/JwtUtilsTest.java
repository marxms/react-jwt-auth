package com.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.reference.config.AppProperties;
import com.reference.security.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class JwtUtilsTest {

    @Autowired
    private JwtUtils jwtUtils;
    @Autowired
    private AppProperties properties;

    private JwtUtils withClock(Clock clock) {
        return new JwtUtils(properties, clock);
    }

    @Test
    void parsesValidToken() {
        String token = jwtUtils.generateAccessToken("alice", List.of("ROLE_USER"));
        JwtUtils.AccessTokenClaims claims = jwtUtils.parse(token);

        assertThat(claims.username()).isEqualTo("alice");
        assertThat(claims.roles()).containsExactly("ROLE_USER");
        assertThat(claims.tokenId()).isNotBlank();
        assertThat(claims.expiresAt()).isAfter(java.time.Instant.now());
    }

    @Test
    void tokenPayloadCarriesSubRolesIssIatExpAndJti() {
        String token = jwtUtils.generateAccessToken("bob", List.of("ROLE_USER", "ROLE_ADMIN"));
        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);

        assertThat(payload).contains("\"sub\":\"bob\"");
        assertThat(payload).contains("\"roles\":[\"ROLE_USER\",\"ROLE_ADMIN\"]");
        assertThat(payload).contains("\"iss\":\"" + properties.jwt().issuer() + "\"");
        assertThat(payload).contains("\"iat\":");
        assertThat(payload).contains("\"exp\":");
        assertThat(payload).contains("\"jti\":");
    }

    @Test
    void rejectsTamperedToken() {
        String token = jwtUtils.generateAccessToken("alice", List.of("ROLE_USER"));
        String[] parts = token.split("\\.");
        char[] payload = parts[1].toCharArray();
        payload[2] = payload[2] == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + new String(payload) + "." + parts[2];

        assertThatThrownBy(() -> jwtUtils.parse(tampered))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        AppProperties otherSecret = new AppProperties(
                new AppProperties.Jwt(
                        Base64.getEncoder().encodeToString(
                                "another-secret-that-is-long-enough-for-hs256".getBytes(StandardCharsets.UTF_8)),
                        properties.jwt().issuer(),
                        properties.jwt().accessTokenTtl(),
                        properties.jwt().refreshTokenTtl()),
                properties.cors(), properties.seed());
        String foreignToken = new JwtUtils(otherSecret, Clock.systemUTC())
                .generateAccessToken("alice", List.of("ROLE_ADMIN"));

        assertThatThrownBy(() -> jwtUtils.parse(foreignToken))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
    }

    @Test
    void rejectsMalformedToken() {
        assertThatThrownBy(() -> jwtUtils.parse("not-a-jwt"))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
        assertThatThrownBy(() -> jwtUtils.parse("a.b.c"))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
        assertThatThrownBy(() -> jwtUtils.parse(""))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
        assertThatThrownBy(() -> jwtUtils.parse(null))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
    }

    @Test
    void rejectsExpiredTokenUsingConfigurableClock() {
        JwtUtils pastClock = withClock(Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-30)));
        String expired = pastClock.generateAccessToken("alice", List.of("ROLE_USER"));

        assertThatThrownBy(() -> jwtUtils.parse(expired))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
    }

    @Test
    void acceptsTokenThatExpiresLaterThanParsingClock() {
        JwtUtils pastClock = withClock(Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-5)));
        String stillValid = pastClock.generateAccessToken("alice", List.of("ROLE_USER"));

        assertThat(jwtUtils.parse(stillValid).username()).isEqualTo("alice");
    }

    @Test
    void rejectsTokenFromAnotherIssuer() {
        AppProperties otherIssuer = new AppProperties(
                new AppProperties.Jwt(properties.jwt().secret(), "other-issuer",
                        properties.jwt().accessTokenTtl(), properties.jwt().refreshTokenTtl()),
                properties.cors(), properties.seed());
        String token = new JwtUtils(otherIssuer, Clock.systemUTC())
                .generateAccessToken("alice", List.of("ROLE_USER"));

        assertThatThrownBy(() -> jwtUtils.parse(token))
                .isInstanceOf(JwtUtils.JwtValidationException.class);
    }

    @Test
    void issuesUniqueJtiPerToken() {
        String first = jwtUtils.parse(jwtUtils.generateAccessToken("alice", List.of("ROLE_USER"))).tokenId();
        String second = jwtUtils.parse(jwtUtils.generateAccessToken("alice", List.of("ROLE_USER"))).tokenId();

        assertThat(first).isNotEqualTo(second);
        assertThat(UUID.fromString(first)).isNotNull();
    }

    @Test
    void refusesToStartWithTooShortSecret() {
        AppProperties weak = new AppProperties(
                new AppProperties.Jwt(
                        Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8)),
                        "iss", Duration.ofMinutes(1), Duration.ofDays(1)),
                properties.cors(), properties.seed());

        assertThatThrownBy(() -> new JwtUtils(weak, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
