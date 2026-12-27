package com.krikbuzz.live.controller;

import com.krikbuzz.live.dto.AuthDtos.AuthResponse;
import com.krikbuzz.live.dto.AuthDtos.LoginRequest;
import com.krikbuzz.live.dto.AuthDtos.SignupRequest;
import com.krikbuzz.live.dto.AuthDtos.UserDto;
import com.krikbuzz.live.security.AuthenticatedUser;
import com.krikbuzz.live.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signup(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> me(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(authService.getUserProfile(user.id()));
    }
}
