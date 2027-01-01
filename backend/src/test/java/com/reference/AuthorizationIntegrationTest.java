package com.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reference.config.AppProperties;
import com.reference.model.User;
import com.reference.repository.UserRepository;
import com.reference.security.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthorizationIntegrationTest {

    private static final String PASSWORD = "SuperSecret123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtUtils jwtUtils;
    @Autowired
    private AppProperties properties;

    private static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Creates a user with the given roles directly in the database and signs in via the API. */
    private String accessTokenFor(String username, List<String> roles) throws Exception {
        if (userRepository.findByUsername(username).isEmpty()) {
            userRepository.save(new User(username, username + "@example.com",
                    passwordEncoder.encode(PASSWORD), roles));
        }
        String body = mockMvc.perform(post("/api/auth/signin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accessToken").asText();
    }

    @Test
    void protectedEndpointsRequireAuthentication() throws Exception {
        for (String path : List.of("/api/user/me", "/api/moderator/panel", "/api/admin/panel")) {
            mockMvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.error").value("Unauthorized"));
        }
    }

    @Test
    void garbageAndTamperedTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/user/me").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        String valid = jwtUtils.generateAccessToken("someone", List.of("ROLE_USER"));
        String[] parts = valid.split("\\.");
        String tampered = parts[0] + "." + parts[1].substring(0, parts[1].length() - 2) + "AA." + parts[2];

        mockMvc.perform(get("/api/user/me").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithForeignKeyIsRejectedWith401() throws Exception {
        AppProperties foreign = new AppProperties(
                new AppProperties.Jwt(
                        Base64.getEncoder().encodeToString(
                                "foreign-secret-key-that-is-long-enough-for-hs256".getBytes(StandardCharsets.UTF_8)),
                        properties.jwt().issuer(), properties.jwt().accessTokenTtl(),
                        properties.jwt().refreshTokenTtl()),
                properties.cors(), properties.seed());
        String forged = new JwtUtils(foreign, Clock.systemUTC())
                .generateAccessToken("admin", List.of("ROLE_ADMIN"));

        mockMvc.perform(get("/api/admin/panel").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsRejectedWith401() throws Exception {
        String username = unique("exp");
        userRepository.save(new User(username, username + "@example.com",
                passwordEncoder.encode(PASSWORD), List.of("ROLE_USER")));
        JwtUtils past = new JwtUtils(properties, Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-30)));
        String expired = past.generateAccessToken(username, List.of("ROLE_USER"));

        mockMvc.perform(get("/api/user/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void userTokenCanReadOwnProfileOnly() throws Exception {
        String username = unique("user");
        String token = accessTokenFor(username, List.of("ROLE_USER"));

        mockMvc.perform(get("/api/user/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.roles[0]").value("ROLE_USER"))
                .andExpect(jsonPath("$.password").doesNotExist());

        mockMvc.perform(get("/api/moderator/panel").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(get("/api/admin/panel").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void moderatorTokenReadsModeratorPanelButNotAdminPanel() throws Exception {
        String username = unique("mod");
        String token = accessTokenFor(username, List.of("ROLE_USER", "ROLE_MODERATOR"));

        mockMvc.perform(get("/api/moderator/panel").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.principal").value(username));

        mockMvc.perform(get("/api/admin/panel").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void adminTokenReadsAllPanels() throws Exception {
        String username = unique("admin");
        String token = accessTokenFor(username, List.of("ROLE_USER", "ROLE_ADMIN"));

        mockMvc.perform(get("/api/admin/panel").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.principal").value(username));

        mockMvc.perform(get("/api/moderator/panel").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/user/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username));
    }

    @Test
    void tokenRoleClaimAloneDoesNotGrantAccessWithoutDatabaseRole() throws Exception {
        // token claims ROLE_ADMIN but the stored user is only ROLE_USER -> authorities come from the DB
        String username = unique("claimspoof");
        userRepository.save(new User(username, username + "@example.com",
                passwordEncoder.encode(PASSWORD), List.of("ROLE_USER")));
        String token = jwtUtils.generateAccessToken(username, List.of("ROLE_ADMIN"));

        mockMvc.perform(get("/api/admin/panel").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void tokenForDeletedUserIsRejectedWith401() throws Exception {
        String username = unique("ghost");
        String token = jwtUtils.generateAccessToken(username, List.of("ROLE_USER"));

        mockMvc.perform(get("/api/user/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        assertThat(userRepository.findByUsername(username)).isEmpty();
    }
}
