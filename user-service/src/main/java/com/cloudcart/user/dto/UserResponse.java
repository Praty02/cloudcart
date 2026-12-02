package com.cloudcart.user.dto;

import com.cloudcart.user.domain.User;
import java.time.Instant;

public record UserResponse(Long id, String name, String email, String role, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail(),
                user.getRole().name(), user.getCreatedAt());
    }
}
