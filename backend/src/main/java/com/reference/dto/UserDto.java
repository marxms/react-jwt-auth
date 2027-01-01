package com.reference.dto;

import com.reference.model.User;
import java.util.List;

/** Safe user representation: never contains the password hash. */
public record UserDto(Long id, String username, String email, List<String> roles) {

    public static UserDto from(User user) {
        return new UserDto(user.getId(), user.getUsername(), user.getEmail(),
                user.getRoles().stream().sorted().toList());
    }
}
