package com.reference.controller;

import java.security.Principal;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.reference.repository.UserRepository;

/**
 * Authenticated and role-protected endpoints. Authorization is enforced in the
 * security filter chain (see {@code SecurityConfig}).
 */
@RestController
public class PanelController {

    private final UserRepository userRepository;

    public PanelController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Profile of the authenticated user. */
    @GetMapping("/api/user/me")
    public ResponseEntity<Map<String, Object>> me(Principal principal) {
        return userRepository.findByUsername(principal.getName())
                .map(user -> ResponseEntity.<Map<String, Object>>ok(Map.of(
                        "id", user.getId(),
                        "username", user.getUsername(),
                        "email", user.getEmail(),
                        "roles", user.getRoles().stream().map(Enum::name).sorted().toList())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Readable by ROLE_MODERATOR and ROLE_ADMIN. */
    @GetMapping("/api/moderator/panel")
    public ResponseEntity<Map<String, Object>> moderatorPanel(Principal principal) {
        return ResponseEntity.ok(Map.of(
                "message", "Moderator panel",
                "username", principal.getName()));
    }

    /** Readable by ROLE_ADMIN only. */
    @GetMapping("/api/admin/panel")
    public ResponseEntity<Map<String, Object>> adminPanel(Principal principal) {
        return ResponseEntity.ok(Map.of(
                "message", "Admin panel",
                "username", principal.getName()));
    }
}
