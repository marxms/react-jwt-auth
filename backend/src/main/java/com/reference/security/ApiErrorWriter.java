package com.reference.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reference.dto.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import org.springframework.http.MediaType;

/** Writes the consistent JSON error payload used by the security entry points. */
final class ApiErrorWriter {

    private ApiErrorWriter() {
    }

    static void write(ObjectMapper objectMapper, HttpServletResponse response, int status, String error, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), new ApiError(Instant.now(), status, error, message));
    }
}
