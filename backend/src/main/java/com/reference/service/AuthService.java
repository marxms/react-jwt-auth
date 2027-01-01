package com.reference.service;

import com.reference.dto.AuthResponse;
import com.reference.dto.SigninRequest;
import com.reference.dto.SignupRequest;
import com.reference.dto.UserDto;
import com.reference.exception.ApiException;
import com.reference.model.User;
import com.reference.repository.UserRepository;
import com.reference.security.JwtUtils;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    /** Every self-registered account gets exactly this role; privileged roles are never assigned. */
    public static final String DEFAULT_ROLE = "ROLE_USER";
    private static final String BAD_CREDENTIALS_MESSAGE = "Invalid username or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtUtils jwtUtils;
    private final RefreshTokenService refreshTokenService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager, JwtUtils jwtUtils,
            RefreshTokenService refreshTokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtUtils = jwtUtils;
        this.refreshTokenService = refreshTokenService;
    }

    @Transactional
    public UserDto signup(SignupRequest request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByUsername(username)) {
            throw new ApiException(HttpStatus.CONFLICT, "Username is already taken");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email is already registered");
        }
        User user = new User(username, email, passwordEncoder.encode(request.password()), List.of(DEFAULT_ROLE));
        return UserDto.from(userRepository.save(user));
    }

    @Transactional
    public AuthResponse signin(SigninRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        } catch (AuthenticationException ex) {
            // Generic message: do not reveal whether the username exists.
            throw new ApiException(HttpStatus.UNAUTHORIZED, BAD_CREDENTIALS_MESSAGE);
        }
        User user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, BAD_CREDENTIALS_MESSAGE));
        return issueTokens(user, refreshTokenService.issueNewFamily(user).rawToken());
    }

    /**
     * Rotates the refresh token and issues a new token pair.
     *
     * <p>{@code noRollbackFor} keeps the replay-detection revocation (revoking the whole token
     * family) committed even though a 401 is raised for the presented token.</p>
     */
    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponse refresh(String rawRefreshToken) {
        RefreshTokenService.RotationResult rotation = refreshTokenService.rotate(rawRefreshToken);
        return issueTokens(rotation.user(), rotation.rawToken());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    private AuthResponse issueTokens(User user, String rawRefreshToken) {
        List<String> roles = user.getRoles().stream().sorted().toList();
        String accessToken = jwtUtils.generateAccessToken(user.getUsername(), roles);
        return new AuthResponse(accessToken, rawRefreshToken, "Bearer",
                jwtUtils.getAccessTokenTtl().toSeconds(), UserDto.from(user));
    }

    /** True when the exception should be reported as bad credentials rather than a server error. */
    public static boolean isBadCredentials(Throwable ex) {
        return ex instanceof BadCredentialsException;
    }
}
