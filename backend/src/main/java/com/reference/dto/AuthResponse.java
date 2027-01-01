package com.reference.dto;

/** Successful signin/refresh payload. */
public record AuthResponse(String accessToken, String refreshToken, String tokenType, long expiresIn,
        UserDto user) {
}
