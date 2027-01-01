package com.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.reference.support.AbstractIntegrationTest;

/** Protected endpoints, the role matrix and access-token rejection cases. */
class SecurityAndJwtIntegrationTest extends AbstractIntegrationTest {

    // ---------- protected endpoints and role matrix ----------

    @Test
    @DisplayName("/api/user/me returns the authenticated user")
    void userMeReturnsProfile() throws Exception {
        createUser("alice", "alice@example.com", "password123");
        String accessToken = signin("alice", "password123").get("accessToken").asText();

        MvcResult result = getWithToken("/api/user/me", accessToken);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode json = json(result);
        assertThat(json.get("username").asText()).isEqualTo("alice");
        assertThat(json.get("email").asText()).isEqualTo("alice@example.com");
        assertThat(json.get("roles").get(0).asText()).isEqualTo("ROLE_USER");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("password");
    }

    @Test
    @DisplayName("role matrix: USER is denied moderator/admin, MODERATOR is denied admin, ADMIN reaches both")
    void roleMatrix() throws Exception {
        createUser("user", "user@example.com", "password123");
        createUser("mod", "mod@example.com", "password123", "ROLE_MODERATOR");
        createUser("admin", "admin@example.com", "password123", "ROLE_ADMIN");

        String userToken = signin("user", "password123").get("accessToken").asText();
        String modToken = signin("mod", "password123").get("accessToken").asText();
        String adminToken = signin("admin", "password123").get("accessToken").asText();

        // ROLE_USER
        assertThat(getWithToken("/api/user/me", userToken).getResponse().getStatus()).isEqualTo(200);
        assertThat(getWithToken("/api/moderator/panel", userToken).getResponse().getStatus()).isEqualTo(403);
        assertThat(getWithToken("/api/admin/panel", userToken).getResponse().getStatus()).isEqualTo(403);

        // ROLE_MODERATOR
        assertThat(getWithToken("/api/user/me", modToken).getResponse().getStatus()).isEqualTo(200);
        assertThat(getWithToken("/api/moderator/panel", modToken).getResponse().getStatus()).isEqualTo(200);
        assertThat(getWithToken("/api/admin/panel", modToken).getResponse().getStatus()).isEqualTo(403);

        // ROLE_ADMIN
        assertThat(getWithToken("/api/user/me", adminToken).getResponse().getStatus()).isEqualTo(200);
        assertThat(getWithToken("/api/moderator/panel", adminToken).getResponse().getStatus()).isEqualTo(200);
        assertThat(getWithToken("/api/admin/panel", adminToken).getResponse().getStatus()).isEqualTo(200);

        // 403 bodies are JSON
        MvcResult forbidden = getWithToken("/api/moderator/panel", userToken);
        assertThat(json(forbidden).get("status").asInt()).isEqualTo(403);
        assertThat(forbidden.getResponse().getContentType()).contains("application/json");
    }

    @Test
    @DisplayName("panel payloads name the panel and the authenticated user")
    void panelPayloads() throws Exception {
        createUser("admin", "admin@example.com", "password123", "ROLE_ADMIN");
        String adminToken = signin("admin", "password123").get("accessToken").asText();

        JsonNode moderator = json(getWithToken("/api/moderator/panel", adminToken));
        assertThat(moderator.get("message").asText()).isEqualTo("Moderator panel");
        assertThat(moderator.get("username").asText()).isEqualTo("admin");

        JsonNode admin = json(getWithToken("/api/admin/panel", adminToken));
        assertThat(admin.get("message").asText()).isEqualTo("Admin panel");
        assertThat(admin.get("username").asText()).isEqualTo("admin");
    }

    // ---------- missing / malformed / tampered / expired tokens ----------

    @Test
    @DisplayName("protected endpoints require a bearer token and answer 401 JSON without one")
    void missingTokenIsUnauthorized() throws Exception {
        for (String path : List.of("/api/user/me", "/api/moderator/panel", "/api/admin/panel")) {
            MvcResult result = mockMvc.perform(get(path)).andReturn();
            assertThat(result.getResponse().getStatus()).isEqualTo(401);
            assertThat(result.getResponse().getContentType()).contains("application/json");
            assertThat(json(result).get("status").asInt()).isEqualTo(401);
        }
    }

    @Test
    @DisplayName("malformed, tampered and wrong-secret tokens are rejected with 401 JSON")
    void invalidTokensAreUnauthorized() throws Exception {
        createUser("alice", "alice@example.com", "password123");
        String accessToken = signin("alice", "password123").get("accessToken").asText();

        // malformed
        MvcResult malformed = getWithToken("/api/user/me", "not.a.jwt");
        assertThat(malformed.getResponse().getStatus()).isEqualTo(401);
        assertThat(json(malformed).get("status").asInt()).isEqualTo(401);

        // tampered payload (signature no longer matches)
        String[] parts = accessToken.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                        .replace("alice", "admin")
                        .getBytes(StandardCharsets.UTF_8));
        String tampered = parts[0] + "." + forgedPayload + "." + parts[2];
        MvcResult tamperedResult = getWithToken("/api/user/me", tampered);
        assertThat(tamperedResult.getResponse().getStatus()).isEqualTo(401);
        assertThat(json(tamperedResult).get("message").asText()).isEqualTo("Access token is invalid");

        // token signed with a different secret
        String wrongSecret = io.jsonwebtoken.Jwts.builder()
                .issuer("react-jwt-auth")
                .subject("alice")
                .claim("roles", List.of("ROLE_ADMIN"))
                .issuedAt(java.util.Date.from(clock.instant()))
                .expiration(java.util.Date.from(clock.instant().plus(Duration.ofMinutes(15))))
                .id("forged")
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                        "a-completely-different-secret-key-0123456789".getBytes(StandardCharsets.UTF_8)),
                        io.jsonwebtoken.Jwts.SIG.HS256)
                .compact();
        assertThat(getWithToken("/api/user/me", wrongSecret).getResponse().getStatus()).isEqualTo(401);

        // wrong issuer with a valid signature over the test secret
        String wrongIssuer = io.jsonwebtoken.Jwts.builder()
                .issuer("some-other-issuer")
                .subject("alice")
                .claim("roles", List.of("ROLE_ADMIN"))
                .issuedAt(java.util.Date.from(clock.instant()))
                .expiration(java.util.Date.from(clock.instant().plus(Duration.ofMinutes(15))))
                .id("wrong-issuer")
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                        jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8)),
                        io.jsonwebtoken.Jwts.SIG.HS256)
                .compact();
        MvcResult wrongIssuerResult = getWithToken("/api/user/me", wrongIssuer);
        assertThat(wrongIssuerResult.getResponse().getStatus()).isEqualTo(401);
        assertThat(json(wrongIssuerResult).get("message").asText()).isEqualTo("Access token is invalid");
    }

    @Test
    @DisplayName("the access token expires after 15 minutes, driven by the injected clock")
    void accessTokenExpiry() throws Exception {
        createUser("alice", "alice@example.com", "password123");
        String accessToken = signin("alice", "password123").get("accessToken").asText();

        advanceClock(Duration.ofMinutes(14));
        assertThat(getWithToken("/api/user/me", accessToken).getResponse().getStatus()).isEqualTo(200);

        advanceClock(Duration.ofMinutes(2));
        MvcResult expired = getWithToken("/api/user/me", accessToken);
        assertThat(expired.getResponse().getStatus()).isEqualTo(401);
        assertThat(expired.getResponse().getContentType()).contains("application/json");
        assertThat(json(expired).get("message").asText()).isEqualTo("Access token has expired");
    }

    @Test
    @DisplayName("a non-bearer Authorization scheme is ignored")
    void nonBearerSchemeIsIgnored() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/user/me")
                        .header("Authorization", "Basic dXNlcjpwYXNz"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
    }

    // ---------- helpers ----------

    private MvcResult getWithToken(String path, String token) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token)).andReturn();
    }
}
