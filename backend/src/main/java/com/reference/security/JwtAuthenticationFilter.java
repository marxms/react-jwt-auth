package com.reference.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Reads {@code Authorization: Bearer <access token>}, validates it and populates
 * the security context.
 *
 * <p>A tampered, malformed, expired or wrong-issuer token never authenticates the
 * request: the context is cleared and the reason is stored on the request under
 * {@link #ERROR_ATTRIBUTE}. Protected endpoints then answer with a JSON 401
 * produced by {@link JsonAuthHandlers}, which reports that reason. Public
 * endpoints (for example {@code /api/auth/logout}) stay reachable even with a
 * stale access token in the header.</p>
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Request attribute holding the reason a presented access token was rejected. */
    public static final String ERROR_ATTRIBUTE = "com.reference.jwtError";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(BEARER_PREFIX.length()).trim();
        try {
            Claims claims = jwtService.parseAndValidate(token);
            String username = claims.getSubject();
            Collection<GrantedAuthority> authorities = extractAuthorities(claims);
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(username, null, authorities);
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (ExpiredJwtException ex) {
            reject(request, "Access token has expired");
        } catch (MalformedJwtException ex) {
            reject(request, "Access token is malformed");
        } catch (JwtException | IllegalArgumentException ex) {
            reject(request, "Access token is invalid");
        }

        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, String reason) {
        SecurityContextHolder.clearContext();
        request.setAttribute(ERROR_ATTRIBUTE, reason);
    }

    private Collection<GrantedAuthority> extractAuthorities(Claims claims) {
        Object rolesClaim = claims.get("roles");
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (rolesClaim instanceof Collection<?> roles) {
            for (Object role : roles) {
                if (role != null) {
                    authorities.add(new SimpleGrantedAuthority(String.valueOf(role)));
                }
            }
        }
        return authorities;
    }
}
