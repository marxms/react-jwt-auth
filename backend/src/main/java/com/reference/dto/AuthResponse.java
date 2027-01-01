package com.reference.dto;

/**
 * Successful authentication payload for sign-in and refresh.
 *
 * @param accessToken signed HS256 JWT
 * @param refreshToken opaque rotation token (only its SHA-256 hash is stored server side)
 * @param tokenType always {@code Bearer}
 * @param expiresIn access-token lifetime in seconds
 * @param user safe user info (no password hash)
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        UserDto user) {
}
