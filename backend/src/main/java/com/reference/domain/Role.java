package com.reference.domain;

/**
 * Authorities assigned to users. The names match the {@code ROLE_*} authorities
 * expected by Spring Security's {@code hasRole(...)} matchers.
 */
public enum Role {
    ROLE_USER,
    ROLE_MODERATOR,
    ROLE_ADMIN
}
