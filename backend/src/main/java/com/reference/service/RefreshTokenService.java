package com.reference.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.reference.config.JwtProperties;
import com.reference.domain.RefreshToken;
import com.reference.domain.User;
import com.reference.exception.InvalidTokenException;
import com.reference.repository.RefreshTokenRepository;

/**
 * Creates, rotates and revokes opaque refresh tokens.
 *
 * <p>Tokens are 256 bits of {@link SecureRandom} output encoded as Base64URL and
 * only their SHA-256 hash is persisted. Each token belongs to a family; rotation
 * keeps the family id, so presenting a revoked/replaced token revokes the whole
 * family and the replacement token is rejected as well.</p>
 */
@Service
public class RefreshTokenService {

    /** Number of random bytes per refresh token (256 bits). */
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();
    private final RefreshTokenRepository refreshTokenRepository;
    private final Duration refreshTokenTtl;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository refreshTokenRepository, JwtProperties properties,
            Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenTtl = properties.getRefreshTokenTtl();
        this.clock = clock;
    }

    /** A token value handed to the client together with its persisted entity. */
    public record IssuedRefreshToken(String token, RefreshToken entity) {
    }

    /** Result of a successful rotation: the new token and the user it belongs to. */
    public record RotationResult(User user, IssuedRefreshToken issued) {
    }

    /** Creates the first token of a new family for the given user. */
    @Transactional
    public IssuedRefreshToken createForNewFamily(User user) {
        return persist(user, UUID.randomUUID().toString());
    }

    /** Looks up a token by its hash without applying any reuse policy. */
    @Transactional(readOnly = true)
    public Optional<RefreshToken> find(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            return Optional.empty();
        }
        return refreshTokenRepository.findByTokenHash(hash(rawToken));
    }

    /**
     * Rotates a refresh token: revokes the presented token, links it to its
     * replacement and issues a new token in the same family.
     *
     * <p>Presenting an unknown, expired, revoked or already replaced token results in
     * an {@link InvalidTokenException} (HTTP 401). When the presented token was
     * already revoked or replaced, the whole family is revoked, so the token that
     * replaced it stops working too.</p>
     *
     * <p>{@code noRollbackFor} is required: the family revocation must be committed
     * even though the request ends with a 401.</p>
     */
    @Transactional(noRollbackFor = InvalidTokenException.class)
    public RotationResult rotate(String rawToken) {
        RefreshToken current = find(rawToken)
                .orElseThrow(() -> new InvalidTokenException("Invalid refresh token"));

        if (current.isRevoked() || current.getReplacedBy() != null) {
            // Reuse of a rotated/revoked token: assume theft and revoke the whole family.
            revokeFamily(current.getFamilyId());
            throw new InvalidTokenException("Invalid refresh token");
        }
        if (isExpired(current)) {
            throw new InvalidTokenException("Invalid refresh token");
        }

        User user = current.getUser();
        IssuedRefreshToken issued = persist(user, current.getFamilyId());
        current.setRevoked(true);
        current.setReplacedBy(issued.entity().getId());
        refreshTokenRepository.save(current);
        return new RotationResult(user, issued);
    }

    /**
     * Revokes an active refresh token (used by logout). Unknown, already revoked,
     * replaced, expired or blank tokens are rejected with a 401.
     */
    @Transactional
    public void revokeActive(String rawToken) {
        RefreshToken token = find(rawToken)
                .orElseThrow(() -> new InvalidTokenException("Invalid refresh token"));
        if (token.isRevoked() || token.getReplacedBy() != null || isExpired(token)) {
            throw new InvalidTokenException("Invalid refresh token");
        }
        token.setRevoked(true);
        refreshTokenRepository.save(token);
    }

    /** Revokes every token of a family that is not revoked yet. */
    @Transactional
    public void revokeFamily(String familyId) {
        List<RefreshToken> family = refreshTokenRepository.findByFamilyId(familyId);
        for (RefreshToken member : family) {
            if (!member.isRevoked()) {
                member.setRevoked(true);
                refreshTokenRepository.save(member);
            }
        }
    }

    private IssuedRefreshToken persist(User user, String familyId) {
        String rawToken = generateRawToken();
        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setFamilyId(familyId);
        entity.setTokenHash(hash(rawToken));
        entity.setExpiresAt(clock.instant().plus(refreshTokenTtl));
        entity.setRevoked(false);
        RefreshToken saved = refreshTokenRepository.save(entity);
        return new IssuedRefreshToken(rawToken, saved);
    }

    private boolean isExpired(RefreshToken token) {
        return !token.getExpiresAt().isAfter(clock.instant());
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 hex hash of a raw refresh token. */
    public static String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    public Instant now() {
        return clock.instant();
    }
}
