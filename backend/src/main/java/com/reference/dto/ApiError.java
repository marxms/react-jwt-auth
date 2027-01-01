package com.reference.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Consistent error payload for every failed request (controller advice and security entry points). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(Instant timestamp, int status, String error, String message, List<FieldViolation> details) {

    public ApiError(Instant timestamp, int status, String error, String message) {
        this(timestamp, status, error, message, null);
    }

    public record FieldViolation(String field, String message) {
    }
}
