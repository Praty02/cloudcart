package com.cloudcart.user.web;

import com.cloudcart.user.dto.UserResponse;
import com.cloudcart.user.service.AuthService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * User endpoints. The API gateway validates the JWT and forwards the caller's identity in
 * {@code X-User-Id} / {@code X-User-Role} headers; services are only reachable through the gateway.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/me")
    public UserResponse me(@RequestHeader("X-User-Id") Long userId) {
        return authService.getUser(userId);
    }

    @GetMapping
    public List<UserResponse> all(@RequestHeader("X-User-Role") String role) {
        if (!"ADMIN".equals(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
        }
        return authService.listUsers();
    }
}
