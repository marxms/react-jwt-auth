package com.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.reference.config.JwtProperties;
import com.reference.domain.Role;
import com.reference.domain.User;
import com.reference.security.JwtService;
import com.reference.support.MutableClock;
import com.reference.support.TestClockConfig;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/** Unit level checks of the JWT service: claims, secret validation and expiry. */
class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-value-that-is-at-least-32-bytes";
    private static final String OTHER_SECRET = "another-unit-test-secret-at-least-32-bytes-long!";

    private JwtProperties properties(String secret) {
        JwtProperties properties = new JwtProperties();
        properties.setSecret(secret);
        properties.setIssuer("react-jwt-auth");
        properties.setAccessTokenTtl(Duration.ofMinutes(15));
        properties.setRefreshTokenTtl(Duration.ofDays(7));
        return properties;
    }

    private User user(String username, Role... roles) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setPassword("hash");
        user.setRoles(new java.util.LinkedHashSet<>(Set.of(roles)));
        return user;
    }

    private MutableClock clock() {
        return new MutableClock(TestClockConfig.START, ZoneOffset.UTC);
    }

    @Test
    @DisplayName("a missing secret fails fast")
    void missingSecretFailsFast() {
        assertThatThrownBy(() -> new JwtService(properties(""), clock()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_JWT_SECRET");
        assertThatThrownBy(() -> new JwtService(properties("   "), clock()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_JWT_SECRET");
    }

    @Test
    @DisplayName("a secret shorter than 32 bytes fails fast")
    void shortSecretFailsFast() {
        assertThatThrownBy(() -> new JwtService(properties("too-short-secret"), clock()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("too short")
                .hasMessageContaining("32");
        // exactly 31 bytes is still rejected, 32 bytes is accepted
        assertThatThrownBy(() -> new JwtService(properties("a".repeat(31)), clock()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(new JwtService(properties("a".repeat(32)), clock())).isNotNull();
    }

    @Test
    @DisplayName("issued tokens carry the required claims and use HS256")
    void issuedTokenClaims() {
        MutableClock clock = clock();
        JwtService service = new JwtService(properties(SECRET), clock);
        String token = service.generateAccessToken(user("alice", Role.ROLE_MODERATOR, Role.ROLE_USER));

        assertThat(token.split("\\.")).hasSize(3);
        String decodedHeader = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[0]),
                StandardCharsets.UTF_8);
        assertThat(decodedHeader).contains("HS256");

        Claims claims = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        assertThat(claims.getSubject()).isEqualTo("alice");
        assertThat(claims.getIssuer()).isEqualTo("react-jwt-auth");
        assertThat(claims.get("roles", List.class)).containsExactly("ROLE_MODERATOR", "ROLE_USER");
        assertThat(claims.getId()).isNotBlank();
        assertThat(claims.getIssuedAt().toInstant()).isEqualTo(TestClockConfig.START);
        assertThat(claims.getExpiration().toInstant()).isEqualTo(TestClockConfig.START.plus(Duration.ofMinutes(15)));
    }

    @Test
    @DisplayName("every token gets a distinct jti")
    void uniqueJti() {
        JwtService service = new JwtService(properties(SECRET), clock());
        User user = user("alice", Role.ROLE_USER);
        Claims first = service.parseAndValidate(service.generateAccessToken(user));
        Claims second = service.parseAndValidate(service.generateAccessToken(user));
        assertThat(first.getId()).isNotEqualTo(second.getId());
    }

    @Test
    @DisplayName("expiry is evaluated against the injected clock")
    void expiryUsesInjectedClock() {
        MutableClock clock = clock();
        JwtService service = new JwtService(properties(SECRET), clock);
        String token = service.generateAccessToken(user("alice", Role.ROLE_USER));

        assertThat(service.parseAndValidate(token).getSubject()).isEqualTo("alice");

        clock.advance(Duration.ofMinutes(14));
        assertThat(service.parseAndValidate(token).getSubject()).isEqualTo("alice");

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertThatThrownBy(() -> service.parseAndValidate(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("tokens signed with another secret are rejected")
    void wrongSecretRejected() {
        JwtService issuer = new JwtService(properties(OTHER_SECRET), clock());
        JwtService validator = new JwtService(properties(SECRET), clock());
        String token = issuer.generateAccessToken(user("alice", Role.ROLE_ADMIN));

        assertThatThrownBy(() -> validator.parseAndValidate(token)).isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("malformed input and wrong issuer are rejected")
    void malformedAndWrongIssuerRejected() {
        MutableClock clock = clock();
        JwtService service = new JwtService(properties(SECRET), clock);

        assertThatThrownBy(() -> service.parseAndValidate("not-a-jwt")).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> service.parseAndValidate("")).isInstanceOf(IllegalArgumentException.class);

        String wrongIssuer = Jwts.builder()
                .issuer("other-issuer")
                .subject("alice")
                .claim("roles", List.of("ROLE_ADMIN"))
                .issuedAt(Date.from(clock.instant()))
                .expiration(Date.from(clock.instant().plus(Duration.ofMinutes(15))))
                .id("id")
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();
        assertThatThrownBy(() -> service.parseAndValidate(wrongIssuer))
                .isInstanceOf(JwtException.class)
                .hasMessageContaining("react-jwt-auth");
    }

    @Test
    @DisplayName("a non-HS256 (HS384) token signed with the same key is rejected")
    void wrongAlgorithmRejected() {
        MutableClock clock = clock();
        JwtService service = new JwtService(properties(SECRET), clock);
        // 48 bytes: valid for HS384, so the signature verifies and only the algorithm check rejects it
        String hs384 = Jwts.builder()
                .issuer("react-jwt-auth")
                .subject("alice")
                .claim("roles", List.of("ROLE_ADMIN"))
                .issuedAt(Date.from(clock.instant()))
                .expiration(Date.from(clock.instant().plus(Duration.ofMinutes(15))))
                .id("id")
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS384)
                .compact();

        assertThat(SECRET.getBytes(StandardCharsets.UTF_8)).hasSize(48);
        assertThatThrownBy(() -> service.parseAndValidate(hs384))
                .isInstanceOf(JwtException.class)
                .hasMessageContaining("HS384");
    }

    @Test
    @DisplayName("issuer and TTL expose the configured values")
    void exposesConfiguration() {
        JwtService service = new JwtService(properties(SECRET), Clock.systemUTC());
        assertThat(service.getIssuer()).isEqualTo("react-jwt-auth");
        assertThat(service.getAccessTokenTtl()).isEqualTo(Duration.ofMinutes(15));
        assertThat(JwtService.MIN_SECRET_BYTES).isEqualTo(32);
    }

    @Test
    @DisplayName("defaults: 15 minute access tokens and react-jwt-auth issuer")
    void defaults() {
        JwtProperties defaults = new JwtProperties();
        assertThat(defaults.getIssuer()).isEqualTo("react-jwt-auth");
        assertThat(defaults.getAccessTokenTtl()).isEqualTo(Duration.ofMinutes(15));
        assertThat(defaults.getRefreshTokenTtl()).isEqualTo(Duration.ofDays(7));
    }
}
