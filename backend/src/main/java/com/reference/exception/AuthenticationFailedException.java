package com.reference.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown for an unknown user or a wrong password. Both cases use the same generic
 * message so responses cannot be used to enumerate users. Maps to HTTP 401.
 */
public class AuthenticationFailedException extends ApiException {

    public AuthenticationFailedException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
