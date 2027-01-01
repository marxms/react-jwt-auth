package com.reference.security;

import java.io.IOException;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Writes JSON error bodies for authentication and authorization failures so
 * that a stateless API never answers with an HTML login page or an empty body.
 */
@Component
public class JsonAuthHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    /** JSON error body shared by the security handlers and the global exception handler. */
    public record ApiErrorBody(Instant timestamp, int status, String error, String message, String path) {
    }

    private final ObjectMapper objectMapper;

    public JsonAuthHandlers(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        Object jwtError = request.getAttribute(JwtAuthenticationFilter.ERROR_ATTRIBUTE);
        String message = jwtError instanceof String reason
                ? reason
                : "Authentication is required to access this resource";
        write(request, response, HttpStatus.UNAUTHORIZED, "Unauthorized", message);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        write(request, response, HttpStatus.FORBIDDEN, "Forbidden",
                "You do not have permission to access this resource");
    }

    /** Writes an {@link ApiErrorBody} as JSON. */
    public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
            String error, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiErrorBody body = new ApiErrorBody(Instant.now(), status.value(), error, message,
                request.getRequestURI());
        objectMapper.writeValue(response.getWriter(), body);
    }
}
