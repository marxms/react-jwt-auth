package com.reference.model;

/**
 * Application roles. The {@code ROLE_} prefix is required by Spring Security's
 * {@code hasRole(...)} expressions.
 */
public enum ERole {
    ROLE_USER,
    ROLE_MODERATOR,
    ROLE_ADMIN
}
