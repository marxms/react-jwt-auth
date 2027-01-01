package com.reference.dto;

import java.util.List;
import java.util.Set;

import com.reference.domain.Role;
import com.reference.domain.User;

/** Safe user projection: never contains the password hash. */
public record UserDto(Long id, String username, String email, List<String> roles) {

    public static UserDto from(User user) {
        Set<Role> roles = user.getRoles();
        return new UserDto(user.getId(), user.getUsername(), user.getEmail(),
                roles.stream().map(Role::name).sorted().toList());
    }
}
