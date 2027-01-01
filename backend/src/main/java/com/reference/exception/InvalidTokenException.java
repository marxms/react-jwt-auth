package com.reference.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a refresh token is unknown, expired, revoked or reused (or when logout
 * is called without a usable refresh token). Maps to HTTP 401.
 */
public class InvalidTokenException extends ApiException {

    public InvalidTokenException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
