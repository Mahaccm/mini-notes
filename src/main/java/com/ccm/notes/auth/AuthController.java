package com.ccm.notes.auth;

import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// GET /api/auth/me -> who is logged in (401 JSON if nobody).
// Login is POST /api/auth/login and logout is POST /api/auth/logout; both are handled by
// Spring Security (see SecurityConfig).
@RestController
@RequestMapping("/api/auth")
class AuthController {

    @GetMapping("/me")
    Map<String, String> me(Authentication authentication) {
        return Map.of("username", authentication.getName());
    }
}
