package com.reference.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.reference.config.JwtProperties;
import com.reference.domain.Role;
import com.reference.domain.User;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * Issues and validates HS256 access tokens with JJWT 0.12.6.
 *
 * <p>Claims: {@code sub} (username), {@code roles}, {@code iss}, {@code iat},
 * {@code exp} and {@code jti}. Every time value comes from the injected
 * {@link Clock}, so expiry can be driven deterministically in tests.</p>
 */
@Service
public class JwtService {

    /** Minimum accepted secret length in UTF-8 bytes (256 bits for HS256). */
    public static final int MIN_SECRET_BYTES = 32;

    private final SecretKey key;
    private final String issuer;
    private final Duration accessTokenTtl;
    private final Clock clock;

    public JwtService(JwtProperties properties, Clock clock) {
        String secret = properties.getSecret();
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException(
                    "APP_JWT_SECRET is not configured: set app.jwt.secret to a value of at least "
                            + MIN_SECRET_BYTES + " bytes");
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "APP_JWT_SECRET is too short: at least " + MIN_SECRET_BYTES
                            + " bytes of UTF-8 are required for HS256 (got " + keyBytes.length + ")");
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.issuer = properties.getIssuer();
        this.accessTokenTtl = properties.getAccessTokenTtl();
        this.clock = clock;
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    public String getIssuer() {
        return issuer;
    }

    /** Issues an HS256 access token for the given user. */
    public String generateAccessToken(User user) {
        Instant now = clock.instant();
        Instant expiry = now.plus(accessTokenTtl);
        List<String> roles = user.getRoles().stream().map(Role::name).sorted().toList();
        return Jwts.builder()
                .issuer(issuer)
                .subject(user.getUsername())
                .claim("roles", roles)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Parses and validates a token: signature, algorithm (HS256), issuer and
     * expiry (evaluated with the injected {@link Clock}).
     *
     * @throws JwtException if the token is malformed, tampered with, expired or
     *                      has the wrong issuer or algorithm
     */
    public Claims parseAndValidate(String token) {
        Jws<Claims> jws = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token);
        String algorithm = jws.getHeader().getAlgorithm();
        if (!"HS256".equals(algorithm)) {
            throw new JwtException("Unsupported JWT algorithm: " + algorithm);
        }
        return jws.getPayload();
    }
}
