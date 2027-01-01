package com.reference.exception;

import org.springframework.http.HttpStatus;

/** Thrown when a resource already exists (duplicate username or email). Maps to HTTP 409. */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
