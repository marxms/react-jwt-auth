package com.reference.exception;

import org.springframework.http.HttpStatus;

/** Base class for API errors that map directly to an HTTP status and message. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
