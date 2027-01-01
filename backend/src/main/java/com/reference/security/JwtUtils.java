package com.reference.security;

import com.reference.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * Creates and validates HS256-signed access tokens (JJWT 0.12.6).
 *
 * <p>Tokens carry {@code sub} (username), {@code roles}, {@code iss}, {@code iat}, {@code exp}
 * and {@code jti}. Signature, algorithm, issuer and expiry are all validated on parse; the
 * {@link Clock} is injectable so expiry tests are deterministic.</p>
 */
@Component
public class JwtUtils {

    public static final String ROLES_CLAIM = "roles";
    private static final String EXPECTED_ALGORITHM = "HS256";

    private final SecretKey key;
    private final String issuer;
    private final Duration accessTokenTtl;
    private final Clock clock;
    private final io.jsonwebtoken.Clock jwtClock;

    public JwtUtils(AppProperties properties, Clock clock) {
        this.key = Keys.hmacShaKeyFor(decodeSecret(properties.jwt().secret()));
        this.issuer = properties.jwt().issuer();
        this.accessTokenTtl = properties.jwt().accessTokenTtl();
        this.clock = clock;
        this.jwtClock = () -> Date.from(this.clock.instant());
    }

    private static byte[] decodeSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("app.jwt.secret (APP_JWT_SECRET) must be configured");
        }
        byte[] decoded;
        try {
            decoded = java.util.Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException ex) {
            // also accept a raw UTF-8 secret as long as it is long enough
            decoded = secret.trim().getBytes(StandardCharsets.UTF_8);
        }
        if (decoded.length < 32) {
            throw new IllegalStateException(
                    "app.jwt.secret (APP_JWT_SECRET) must decode to at least 32 bytes (256 bits)");
        }
        return decoded;
    }

    /** Issues a signed access token for the given subject and roles. */
    public String generateAccessToken(String username, Collection<String> roles) {
        Instant now = clock.instant();
        Instant expiry = now.plus(accessTokenTtl);
        return Jwts.builder()
                .subject(username)
                .claim(ROLES_CLAIM, roles == null ? List.of() : List.copyOf(roles))
                .issuer(issuer)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    /**
     * Validates the token and returns its claims.
     *
     * @throws JwtValidationException when the token is malformed, tampered with, expired, signed
     *     with the wrong algorithm/key or issued by another issuer
     */
    public AccessTokenClaims parse(String token) {
        if (token == null || token.isBlank()) {
            throw new JwtValidationException("Invalid or expired token");
        }
        try {
            Jws<Claims> jws = Jwts.parser()
                    .verifyWith(key)
                    .clock(jwtClock)
                    .requireIssuer(issuer)
                    .build()
                    .parseSignedClaims(token);

            String algorithm = jws.getHeader().getAlgorithm();
            if (!EXPECTED_ALGORITHM.equals(algorithm)) {
                throw new JwtValidationException("Unsupported token algorithm");
            }

            Claims claims = jws.getPayload();
            String username = claims.getSubject();
            if (username == null || username.isBlank()) {
                throw new JwtValidationException("Invalid or expired token");
            }
            Date expiration = claims.getExpiration();
            if (expiration == null) {
                throw new JwtValidationException("Invalid or expired token");
            }
            List<String> roles = extractRoles(claims);
            return new AccessTokenClaims(username, roles, claims.getId(), expiration.toInstant());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new JwtValidationException("Invalid or expired token", ex);
        }
    }

    private static List<String> extractRoles(Claims claims) {
        Object raw = claims.get(ROLES_CLAIM);
        if (raw instanceof Collection<?> collection) {
            return collection.stream().filter(java.util.Objects::nonNull)
                    .map(Object::toString)
                    .toList();
        }
        if (raw instanceof String single) {
            return List.of(single);
        }
        return List.of();
    }

    /** Validated access-token payload. */
    public record AccessTokenClaims(String username, List<String> roles, String tokenId, Instant expiresAt) {
    }

    /** Raised for any token that must not be accepted. */
    public static class JwtValidationException extends RuntimeException {
        public JwtValidationException(String message) {
            super(message);
        }

        public JwtValidationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
