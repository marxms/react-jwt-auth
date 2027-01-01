package com.reference.service;

import com.reference.config.AppProperties;
import com.reference.exception.ApiException;
import com.reference.model.RefreshToken;
import com.reference.model.User;
import com.reference.repository.RefreshTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues, verifies, rotates and revokes opaque refresh tokens.
 *
 * <p>Raw tokens are 256-bit random values handed to the client exactly once; only their
 * SHA-256 hex digest is persisted. Every token derived from one sign-in shares a
 * {@code familyId}, so replaying an already-rotated token revokes the whole family.</p>
 */
@Service
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32;
    private static final String INVALID_TOKEN_MESSAGE = "Invalid or expired refresh token";

    private final RefreshTokenRepository repository;
    private final AppProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository repository, AppProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** Creates a new token family for a sign-in and returns the raw token value. */
    @Transactional
    public IssuedRefreshToken issueNewFamily(User user) {
        return issue(user, UUID.randomUUID().toString());
    }

    @Transactional
    public Optional<RefreshToken> findByRawToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return repository.findByTokenHash(sha256(rawToken));
    }

    /**
     * Validates and rotates the presented token: the old token is revoked, linked to its
     * replacement, and a fresh token is issued in the same family.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public RotationResult rotate(String rawToken) {
        RefreshToken existing = findByRawToken(rawToken)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, INVALID_TOKEN_MESSAGE));

        if (existing.isRevoked()) {
            // Replay of an already-rotated token: assume theft and revoke the whole family.
            if (existing.getReplacedByHash() != null) {
                repository.revokeFamily(existing.getFamilyId());
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, INVALID_TOKEN_MESSAGE);
        }
        if (isExpired(existing)) {
            existing.setRevoked(true);
            repository.save(existing);
            throw new ApiException(HttpStatus.UNAUTHORIZED, INVALID_TOKEN_MESSAGE);
        }

        User user = existing.getUser();
        IssuedRefreshToken replacement = issue(user, existing.getFamilyId());
        existing.setRevoked(true);
        existing.setReplacedByHash(replacement.tokenHash());
        repository.save(existing);
        return new RotationResult(user, replacement.rawToken(), replacement.tokenHash());
    }

    /**
     * Revokes the presented token.
     *
     * @throws ApiException 401 when the token is unknown or already revoked (documented,
     *     non-idempotent logout behaviour)
     */
    @Transactional
    public void revoke(String rawToken) {
        RefreshToken token = findByRawToken(rawToken)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, INVALID_TOKEN_MESSAGE));
        if (token.isRevoked()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, INVALID_TOKEN_MESSAGE);
        }
        token.setRevoked(true);
        repository.save(token);
    }

    /** Revokes every token of the family the given raw token belongs to. */
    @Transactional
    public void revokeFamilyOf(String rawToken) {
        findByRawToken(rawToken).ifPresent(token -> repository.revokeFamily(token.getFamilyId()));
    }

    @Transactional(readOnly = true)
    public boolean isExpired(RefreshToken token) {
        return token.getExpiresAt().isBefore(clock.instant());
    }

    private IssuedRefreshToken issue(User user, String familyId) {
        byte[] randomBytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String hash = sha256(rawToken);
        Instant expiresAt = clock.instant().plus(properties.jwt().refreshTokenTtl());
        repository.save(new RefreshToken(user, hash, familyId, expiresAt));
        return new IssuedRefreshToken(rawToken, hash, familyId, expiresAt);
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    /** Newly issued refresh token (the raw value is never stored). */
    public record IssuedRefreshToken(String rawToken, String tokenHash, String familyId, Instant expiresAt) {
    }

    /** Result of a successful rotation. */
    public record RotationResult(User user, String rawToken, String tokenHash) {
    }
}
