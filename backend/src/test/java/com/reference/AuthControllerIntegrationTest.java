package com.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reference.model.User;
import com.reference.repository.RefreshTokenRepository;
import com.reference.repository.UserRepository;
import com.reference.security.JwtUtils;
import com.reference.service.RefreshTokenService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RefreshTokenRepository refreshTokenRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private RefreshTokenService refreshTokenService;

    private static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    private String signupBody(String username, String email, String password) throws Exception {
        return objectMapper.writeValueAsString(java.util.Map.of(
                "username", username, "email", email, "password", password));
    }

    private MvcResult signin(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/signin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("username", username, "password", password))))
                .andReturn();
    }

    @Test
    void signupCreatesUserWith201AndHashedPassword() throws Exception {
        String username = unique("alice");
        String rawPassword = "SuperSecret123";

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", rawPassword)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.email").value(username + "@example.com"))
                .andExpect(jsonPath("$.roles[0]").value("ROLE_USER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        User saved = userRepository.findByUsername(username).orElseThrow();
        assertThat(saved.getPassword()).isNotEqualTo(rawPassword);
        assertThat(saved.getPassword()).startsWith("$2");
        assertThat(passwordEncoder.matches(rawPassword, saved.getPassword())).isTrue();
        assertThat(saved.getRoles()).containsExactly("ROLE_USER");
    }

    @Test
    void signupIgnoresClientSuppliedPrivilegedRoles() throws Exception {
        String username = unique("escalate");
        String body = objectMapper.writeValueAsString(java.util.Map.of(
                "username", username,
                "email", username + "@example.com",
                "password", "SuperSecret123",
                "roles", new String[] {"ROLE_ADMIN"},
                "role", new String[] {"admin"}));

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("ROLE_USER"));

        assertThat(userRepository.findByUsername(username).orElseThrow().getRoles())
                .containsExactly("ROLE_USER");
    }

    @Test
    void signupRejectsDuplicateUsernameWith409() throws Exception {
        String username = unique("dup");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, unique("other") + "@example.com", "SuperSecret123")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    void signupRejectsDuplicateEmailWith409() throws Exception {
        String email = unique("shared") + "@example.com";
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(unique("first"), email, "SuperSecret123")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(unique("second"), email, "SuperSecret123")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void signupValidatesFields() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "username", "ab",
                                "email", "not-an-email",
                                "password", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.details").isArray());

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("username", "", "email", "", "password", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void signinReturnsAccessAndRefreshTokens() throws Exception {
        String username = unique("bob");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/signin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("username", username, "password", "SuperSecret123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.user.username").value(username))
                .andExpect(jsonPath("$.user.roles[0]").value("ROLE_USER"))
                .andExpect(jsonPath("$.user.password").doesNotExist());
    }

    @Test
    void signinRejectsWrongPasswordWith401() throws Exception {
        String username = unique("carol");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/signin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("username", username, "password", "WrongPassword1"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void signinRejectsUnknownUserWith401() throws Exception {
        mockMvc.perform(post("/api/auth/signin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("username", unique("ghost"), "password", "SuperSecret123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void refreshRotatesTokensAndRejectsReuse() throws Exception {
        String username = unique("dave");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        JsonNode signin = objectMapper.readTree(signin(username, "SuperSecret123").getResponse().getContentAsString());
        String firstRefresh = signin.get("refreshToken").asText();
        String firstAccess = signin.get("accessToken").asText();

        MvcResult refreshed = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", firstRefresh))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();

        JsonNode rotated = objectMapper.readTree(refreshed.getResponse().getContentAsString());
        String secondRefresh = rotated.get("refreshToken").asText();
        assertThat(secondRefresh).isNotEqualTo(firstRefresh);
        assertThat(rotated.get("accessToken").asText()).isNotEqualTo(firstAccess);

        // the replaced token stops working
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", firstRefresh))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // replay revoked the whole family, so the rotated token is no longer usable either
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", secondRefresh))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshAcceptsChainedRotation() throws Exception {
        String username = unique("erin");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        String token = objectMapper.readTree(signin(username, "SuperSecret123").getResponse().getContentAsString())
                .get("refreshToken").asText();

        for (int i = 0; i < 2; i++) {
            MvcResult result = mockMvc.perform(post("/api/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", token))))
                    .andExpect(status().isOk())
                    .andReturn();
            token = objectMapper.readTree(result.getResponse().getContentAsString()).get("refreshToken").asText();
        }
    }

    @Test
    void refreshRejectsUnknownTokenWith401() throws Exception {
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("refreshToken", "this-token-does-not-exist"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void refreshRejectsExpiredTokenWith401() throws Exception {
        String username = unique("expired");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());
        User user = userRepository.findByUsername(username).orElseThrow();

        RefreshTokenService.IssuedRefreshToken issued = refreshTokenService.issueNewFamily(user);
        com.reference.model.RefreshToken stored = refreshTokenRepository
                .findByTokenHash(issued.tokenHash()).orElseThrow();
        stored.setExpiresAt(java.time.Instant.now().minusSeconds(1));
        refreshTokenRepository.save(stored);
        assertThat(refreshTokenService.isExpired(stored)).isTrue();

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("refreshToken", issued.rawToken()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // the expired token was revoked and cannot be reused
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("refreshToken", issued.rawToken()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTokenAndSubsequentRefreshFails() throws Exception {
        String username = unique("frank");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        String refreshToken = objectMapper.readTree(
                        signin(username, "SuperSecret123").getResponse().getContentAsString())
                .get("refreshToken").asText();

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", refreshToken))))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", refreshToken))))
                .andExpect(status().isUnauthorized());

        // second logout on the already-revoked token is rejected (documented, non-idempotent)
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", refreshToken))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRejectsUnknownTokenWith401() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("refreshToken", "nope"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void refreshTokenIsStoredOnlyAsSha256Hash() throws Exception {
        String username = unique("hash");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        String refreshToken = objectMapper.readTree(
                        signin(username, "SuperSecret123").getResponse().getContentAsString())
                .get("refreshToken").asText();

        assertThat(refreshTokenService.findByRawToken(refreshToken)).isPresent();
        assertThat(refreshTokenRepository.findAll())
                .allSatisfy(token -> assertThat(token.getTokenHash()).doesNotContain(refreshToken));
        assertThat(refreshTokenService.findByRawToken(refreshToken).orElseThrow().getTokenHash())
                .hasSize(64)
                .matches("[0-9a-f]{64}");
    }

    @Test
    void accessTokenCarriesExpectedClaims() throws Exception {
        String username = unique("claims");
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(username, username + "@example.com", "SuperSecret123")))
                .andExpect(status().isCreated());

        String accessToken = objectMapper.readTree(
                        signin(username, "SuperSecret123").getResponse().getContentAsString())
                .get("accessToken").asText();

        JwtUtils.AccessTokenClaims claims = jwtUtils.parse(accessToken);
        assertThat(claims.username()).isEqualTo(username);
        assertThat(claims.roles()).containsExactly("ROLE_USER");
        assertThat(claims.tokenId()).isNotBlank();
        assertThat(claims.expiresAt()).isNotNull();
    }

    @Autowired
    private JwtUtils jwtUtils;
}
