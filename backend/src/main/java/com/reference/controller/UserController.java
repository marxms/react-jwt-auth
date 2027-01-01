package com.reference.controller;

import com.reference.dto.UserDto;
import com.reference.exception.ApiException;
import com.reference.model.User;
import com.reference.repository.UserRepository;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class UserController {

    private final UserRepository userRepository;

    public UserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Any authenticated user may read their own profile. */
    @GetMapping("/user/me")
    public UserDto me(Principal principal) {
        User user = userRepository.findByUsername(principal.getName())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Authentication is required"));
        return UserDto.from(user);
    }

    /** Resources reserved to {@code ROLE_MODERATOR} or {@code ROLE_ADMIN}. */
    @GetMapping("/moderator/panel")
    public PanelResponse moderatorPanel(Principal principal) {
        return new PanelResponse("Moderator panel content", principal.getName(),
                List.of("moderate-content", "view-reports"));
    }

    /** Resources reserved to {@code ROLE_ADMIN}. */
    @GetMapping("/admin/panel")
    public PanelResponse adminPanel(Principal principal) {
        return new PanelResponse("Admin panel content", principal.getName(),
                List.of("manage-users", "manage-roles"));
    }

    public record PanelResponse(String message, String principal, List<String> permissions) {
    }
}
