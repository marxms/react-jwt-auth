package com.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.reference.domain.RefreshToken;
import com.reference.domain.Role;
import com.reference.domain.User;
import com.reference.service.RefreshTokenService;
import com.reference.support.AbstractIntegrationTest;

/** Signup, signin, refresh rotation/family revocation and logout behaviour. */
class AuthControllerIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private PasswordEncoder passwordEncoder;

    // ---------- signup ----------

    @Test
    @DisplayName("signup returns 201 with a safe user DTO and stores a BCrypt hash")
    void signupSuccess() throws Exception {
        MvcResult result = postJson("/api/auth/signup",
                Map.of("username", "alice", "email", "alice@example.com", "password", "password123"));

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("password");
        assertThat(body).doesNotContain("password123");

        JsonNode json = json(result);
        assertThat(json.get("username").asText()).isEqualTo("alice");
        assertThat(json.get("email").asText()).isEqualTo("alice@example.com");
        assertThat(json.get("id").asLong()).isPositive();
        assertThat(json.get("roles")).hasSize(1);
        assertThat(json.get("roles").get(0).asText()).isEqualTo("ROLE_USER");

        User stored = userRepository.findByUsername("alice").orElseThrow();
        assertThat(stored.getPassword()).isNotEqualTo("password123");
        assertThat(stored.getPassword()).startsWith("$2");
        assertThat(passwordEncoder.matches("password123", stored.getPassword())).isTrue();
        assertThat(stored.getRoles()).containsExactly(Role.ROLE_USER);
        assertThat(stored.getCreatedAt()).isNotNull();
        assertThat(stored.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("signup ignores client supplied roles and assigns only ROLE_USER")
    void signupIgnoresClientRoles() throws Exception {
        MvcResult result = postJson("/api/auth/signup", Map.of(
                "username", "mallory",
                "email", "mallory@example.com",
                "password", "password123",
                "roles", List.of("ROLE_ADMIN", "ROLE_MODERATOR")));

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        assertThat(json(result).get("roles")).hasSize(1);
        assertThat(json(result).get("roles").get(0).asText()).isEqualTo("ROLE_USER");
        assertThat(userRepository.findByUsername("mallory").orElseThrow().getRoles())
                .containsExactly(Role.ROLE_USER);
    }

    @Test
    @DisplayName("signup with duplicate username returns 409")
    void signupDuplicateUsername() throws Exception {
        postJson("/api/auth/signup",
                Map.of("username", "alice", "email", "alice@example.com", "password", "password123"));
        MvcResult result = postJson("/api/auth/signup",
                Map.of("username", "alice", "email", "other@example.com", "password", "password123"));

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(result).get("status").asInt()).isEqualTo(409);
        assertThat(json(result).get("message").asText()).isEqualTo("Username is already taken");
    }

    @Test
    @DisplayName("signup with duplicate email returns 409")
    void signupDuplicateEmail() throws Exception {
        postJson("/api/auth/signup",
                Map.of("username", "alice", "email", "alice@example.com", "password", "password123"));
        MvcResult result = postJson("/api/auth/signup",
                Map.of("username", "alice2", "email", "alice@example.com", "password", "password123"));

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(result).get("message").asText()).isEqualTo("Email is already in use");
    }

    @Test
    @DisplayName("signup with invalid fields returns 400 with field errors")
    void signupValidation() throws Exception {
        // username too short
        assertThat(postJson("/api/auth/signup",
                Map.of("username", "ab", "email", "ab@example.com", "password", "password123"))
                .getResponse().getStatus()).isEqualTo(400);

        // username blank
        assertThat(postJson("/api/auth/signup",
                Map.of("username", "   ", "email", "ab@example.com", "password", "password123"))
                .getResponse().getStatus()).isEqualTo(400);

        // username too long
        assertThat(postJson("/api/auth/signup",
                Map.of("username", "a".repeat(51), "email", "long@example.com", "password", "password123"))
                .getResponse().getStatus()).isEqualTo(400);

        // invalid email
        MvcResult badEmail = postJson("/api/auth/signup",
                Map.of("username", "alice", "email", "not-an-email", "password", "password123"));
        assertThat(badEmail.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(badEmail).get("fieldErrors").has("email")).isTrue();

        // password too short
        MvcResult shortPassword = postJson("/api/auth/signup",
                Map.of("username", "alice", "email", "alice@example.com", "password", "short12"));
        assertThat(shortPassword.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(shortPassword).get("fieldErrors").has("password")).isTrue();

        assertThat(userRepository.count()).isZero();
    }

    // ---------- signin ----------

    @Test
    @DisplayName("signin returns the exact response payload and a persisted refresh token hash")
    void signinSuccess() throws Exception {
        createUser("alice", "alice@example.com", "password123");

        MvcResult result = mockMvc.perform(post("/api/auth/signin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "alice", "password", "password123"))))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode json = json(result);
        assertThat(json.get("accessToken").asText()).isNotBlank();
        assertThat(json.get("refreshToken").asText()).isNotBlank();
        assertThat(json.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(json.get("expiresIn").asLong()).isEqualTo(900L);
        JsonNode user = json.get("user");
        assertThat(user.get("username").asText()).isEqualTo("alice");
        assertThat(user.get("email").asText()).isEqualTo("alice@example.com");
        assertThat(user.get("roles").get(0).asText()).isEqualTo("ROLE_USER");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("password");

        // only the SHA-256 hash of the refresh token is persisted
        String rawRefreshToken = json.get("refreshToken").asText();
        RefreshToken stored = refreshTokenRepository
                .findByTokenHash(RefreshTokenService.hash(rawRefreshToken)).orElseThrow();
        assertThat(stored.getTokenHash()).isNotEqualTo(rawRefreshToken);
        assertThat(stored.getTokenHash()).hasSize(64);
        assertThat(stored.getUser().getUsername()).isEqualTo("alice");
        assertThat(stored.getExpiresAt()).isEqualTo(clock.instant().plus(Duration.ofDays(7)));
        assertThat(stored.isRevoked()).isFalse();
        assertThat(stored.getFamilyId()).isNotBlank();
    }

    @Test
    @DisplayName("signin with wrong password and unknown user both return 401 with the same message")
    void signinFailuresAreIndistinguishable() throws Exception {
        createUser("alice", "alice@example.com", "password123");

        MvcResult wrongPassword = postJson("/api/auth/signin",
                Map.of("username", "alice", "password", "wrongpassword"));
        MvcResult unknownUser = postJson("/api/auth/signin",
                Map.of("username", "nobody", "password", "password123"));

        assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknownUser.getResponse().getStatus()).isEqualTo(401);
        assertThat(json(wrongPassword).get("message").asText())
                .isEqualTo(json(unknownUser).get("message").asText())
                .isEqualTo("Invalid username or password");
        assertThat(refreshTokenRepository.count()).isZero();
    }

    // ---------- refresh ----------

    @Test
    @DisplayName("refresh rotates the token, revokes the old one and keeps the family id")
    void refreshRotation() throws Exception {
        createUser("alice", "alice@example.com", "password123");
        String originalRefreshToken = signin("alice", "password123").get("refreshToken").asText();

        MvcResult result = postJson("/api/auth/refresh", Map.of("refreshToken", originalRefreshToken));

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode json = json(result);
        String newRefreshToken = json.get("refreshToken").asText();
        assertThat(newRefreshToken).isNotEqualTo(originalRefreshToken);
        assertThat(json.get("accessToken").asText()).isNotBlank();
        assertThat(json.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(json.get("expiresIn").asLong()).isEqualTo(900L);

        RefreshToken oldToken = refreshTokenRepository
                .findByTokenHash(RefreshTokenService.hash(originalRefreshToken)).orElseThrow();
        RefreshToken newToken = refreshTokenRepository
                .findByTokenHash(RefreshTokenService.hash(newRefreshToken)).orElseThrow();
        assertThat(oldToken.isRevoked()).isTrue();
        assertThat(oldToken.getReplacedBy()).isEqualTo(newToken.getId());
        assertThat(newToken.getFamilyId()).isEqualTo(oldToken.getFamilyId());
        assertThat(newToken.isRevoked()).isFalse();

        // the rotated token still works
        assertThat(postJson("/api/auth/refresh", Map.of("refreshToken", newRefreshToken))
                .getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("replaying a rotated token revokes the whole family so the replacement is rejected too")
    void refreshReplayRevokesFamily() throws Exception {
        createUser("alice", "alice@example.com", "password123");
        String original = signin("alice", "password123").get("refreshToken").asText();

        String replacement = json(postJson("/api/auth/refresh", Map.of("refreshToken", original)))
                .get("refreshToken").asText();

        // replay of the already revoked token
        MvcResult replay = postJson("/api/auth/refresh", Map.of("refreshToken", original));
        assertThat(replay.getResponse().getStatus()).isEqualTo(401);
        assertThat(json(replay).get("message").asText()).isEqualTo("Invalid refresh token");

        // the replacement must now be rejected as well (family revocation committed)
        MvcResult afterReplay = postJson("/api/auth/refresh", Map.of("refreshToken", replacement));
        assertThat(afterReplay.getResponse().getStatus()).isEqualTo(401);

        assertThat(refreshTokenRepository.findByFamilyId(
                refreshTokenRepository.findByTokenHash(RefreshTokenService.hash(replacement))
                        .orElseThrow().getFamilyId()))
                .allMatch(RefreshToken::isRevoked);
    }

    @Test
    @DisplayName("refresh with an unknown, blank or expired token returns 401")
    void refreshRejections() throws Exception {
        assertThat(postJson("/api/auth/refresh", Map.of("refreshToken", "does-not-exist"))
                .getResponse().getStatus()).isEqualTo(401);
        assertThat(postJson("/api/auth/refresh", Map.of("refreshToken", ""))
                .getResponse().getStatus()).isEqualTo(401);
        assertThat(postJson("/api/auth/refresh", Map.of())
                .getResponse().getStatus()).isEqualTo(401);

        createUser("alice", "alice@example.com", "password123");
        String refreshToken = signin("alice", "password123").get("refreshToken").asText();

        // 7 days later the refresh token has expired (driven by the injected clock)
        advanceClock(Duration.ofDays(7));
        MvcResult expired = postJson("/api/auth/refresh", Map.of("refreshToken", refreshToken));
        assertThat(expired.getResponse().getStatus()).isEqualTo(401);
        assertThat(json(expired).get("message").asText()).isEqualTo("Invalid refresh token");
    }

    // ---------- logout ----------

    @Test
    @DisplayName("logout revokes an active refresh token with 204 and the token then fails")
    void logoutRevokesToken() throws Exception {
        createUser("alice", "alice@example.com", "password123");
        String refreshToken = signin("alice", "password123").get("refreshToken").asText();

        MvcResult logout = postJson("/api/auth/logout", Map.of("refreshToken", refreshToken));
        assertThat(logout.getResponse().getStatus()).isEqualTo(204);
        assertThat(logout.getResponse().getContentAsString()).isEmpty();

        assertThat(refreshTokenRepository.findByTokenHash(RefreshTokenService.hash(refreshToken))
                .orElseThrow().isRevoked()).isTrue();
        assertThat(postJson("/api/auth/refresh", Map.of("refreshToken", refreshToken))
                .getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("logout with unknown, already revoked or missing token returns 401")
    void logoutRejections() throws Exception {
        assertThat(postJson("/api/auth/logout", Map.of("refreshToken", "unknown-token"))
                .getResponse().getStatus()).isEqualTo(401);
        assertThat(postJson("/api/auth/logout", Map.of("refreshToken", ""))
                .getResponse().getStatus()).isEqualTo(401);

        MvcResult missingBody = mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        assertThat(missingBody.getResponse().getStatus()).isEqualTo(401);

        createUser("alice", "alice@example.com", "password123");
        String refreshToken = signin("alice", "password123").get("refreshToken").asText();
        assertThat(postJson("/api/auth/logout", Map.of("refreshToken", refreshToken))
                .getResponse().getStatus()).isEqualTo(204);

        // second logout with the same (now revoked) token is a 401, not an idempotent 204
        assertThat(postJson("/api/auth/logout", Map.of("refreshToken", refreshToken))
                .getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("logout still works when the access token is expired")
    void logoutWorksWithExpiredAccessToken() throws Exception {
        createUser("alice", "alice@example.com", "password123");
        JsonNode auth = signin("alice", "password123");
        String accessToken = auth.get("accessToken").asText();
        String refreshToken = auth.get("refreshToken").asText();

        advanceClock(Duration.ofMinutes(16));

        // the expired access token is rejected on a protected endpoint
        assertThat(mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/user/me").header("Authorization", "Bearer " + accessToken))
                .andReturn().getResponse().getStatus()).isEqualTo(401);

        // but logout only needs the refresh token
        MvcResult logout = mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer " + accessToken)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andReturn();
        assertThat(logout.getResponse().getStatus()).isEqualTo(204);
    }
}
