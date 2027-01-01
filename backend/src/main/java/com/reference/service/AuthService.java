package com.reference.service;

import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.reference.domain.Role;
import com.reference.domain.User;
import com.reference.dto.AuthResponse;
import com.reference.dto.SigninRequest;
import com.reference.dto.SignupRequest;
import com.reference.dto.UserDto;
import com.reference.exception.AuthenticationFailedException;
import com.reference.exception.ConflictException;
import com.reference.exception.InvalidTokenException;
import com.reference.repository.UserRepository;
import com.reference.security.JwtService;

/** Signup, signin, refresh rotation and logout. */
@Service
public class AuthService {

    /** Single generic message for both unknown users and wrong passwords. */
    public static final String BAD_CREDENTIALS_MESSAGE = "Invalid username or password";
    /** Single generic message for every rejected refresh token situation. */
    public static final String INVALID_REFRESH_TOKEN_MESSAGE = "Invalid refresh token";

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, RefreshTokenService refreshTokenService,
            PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.refreshTokenService = refreshTokenService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /**
     * Registers a user with ROLE_USER only. Client supplied roles are ignored.
     * Duplicate username or email results in a 409.
     */
    @Transactional
    public UserDto signup(SignupRequest request) {
        String username = request.username().trim();
        String email = request.email().trim();

        if (userRepository.existsByUsername(username)) {
            throw new ConflictException("Username is already taken");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Email is already in use");
        }

        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.password()));
        Set<Role> roles = new LinkedHashSet<>();
        roles.add(Role.ROLE_USER);
        user.setRoles(roles);

        return UserDto.from(userRepository.save(user));
    }

    /** Verifies credentials and returns a fresh access/refresh token pair. */
    @Transactional
    public AuthResponse signin(SigninRequest request) {
        User user = userRepository.findByUsername(request.username().trim())
                .orElseThrow(() -> new AuthenticationFailedException(BAD_CREDENTIALS_MESSAGE));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new AuthenticationFailedException(BAD_CREDENTIALS_MESSAGE);
        }

        RefreshTokenService.IssuedRefreshToken refresh =
                refreshTokenService.createForNewFamily(user);
        return buildResponse(user, refresh);
    }

    /**
     * Rotates the refresh token: revokes the old one and returns a new pair.
     * Intentionally not {@code @Transactional} here: the transaction boundary that
     * must commit a family revocation before the 401 propagates is
     * {@link RefreshTokenService#rotate(String)}.
     */
    public AuthResponse refresh(String rawRefreshToken) {
        RefreshTokenService.RotationResult rotation = refreshTokenService.rotate(rawRefreshToken);
        return buildResponse(rotation.user(), rotation.issued());
    }

    /** Revokes the presented refresh token; unknown or already revoked tokens are a 401. */
    public void logout(String rawRefreshToken) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            throw new InvalidTokenException(INVALID_REFRESH_TOKEN_MESSAGE);
        }
        refreshTokenService.revokeActive(rawRefreshToken);
    }

    private AuthResponse buildResponse(User user, RefreshTokenService.IssuedRefreshToken refresh) {
        String accessToken = jwtService.generateAccessToken(user);
        long expiresIn = jwtService.getAccessTokenTtl().toSeconds();
        return new AuthResponse(accessToken, refresh.token(), "Bearer", expiresIn, UserDto.from(user));
    }
}
