package com.reference.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reference.repository.RefreshTokenRepository;
import com.reference.repository.UserRepository;

/** Shared MockMvc setup, a mutable clock and small request helpers. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected RefreshTokenRepository refreshTokenRepository;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected com.reference.config.JwtProperties jwtProperties;

    @Autowired
    protected com.reference.security.JwtService jwtService;

    @BeforeEach
    void resetState() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        clock.setInstant(TestClockConfig.START);
    }

    /** Posts JSON and returns the raw MVC result. */
    protected MvcResult postJson(String path, Object body) throws Exception {
        return mockMvc.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body == null ? "" : objectMapper.writeValueAsString(body)))
                .andReturn();
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    /** Signs up a user with the given roles forced in the database. */
    protected void createUser(String username, String email, String password, String... roles) {
        try {
            postJson("/api/auth/signup", Map.of("username", username, "email", email, "password", password));
        } catch (Exception ex) {
            throw new IllegalStateException("signup failed for " + username, ex);
        }
        if (roles.length > 0) {
            userRepository.findByUsername(username).ifPresent(user -> {
                java.util.Set<com.reference.domain.Role> roleSet = new java.util.LinkedHashSet<>();
                for (String role : roles) {
                    roleSet.add(com.reference.domain.Role.valueOf(role));
                }
                user.setRoles(roleSet);
                userRepository.save(user);
            });
        }
    }

    /** Signs in and returns the parsed AuthResponse JSON. */
    protected JsonNode signin(String username, String password) throws Exception {
        MvcResult result = postJson("/api/auth/signin",
                Map.of("username", username, "password", password));
        return json(result);
    }

    protected void advanceClock(Duration duration) {
        clock.advance(duration);
    }
}
