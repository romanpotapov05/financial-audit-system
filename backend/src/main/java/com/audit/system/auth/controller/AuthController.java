package com.audit.system.auth.controller;

import com.audit.system.auth.dto.AuthResponse;
import com.audit.system.auth.dto.CurrentUserResponse;
import com.audit.system.auth.dto.LoginRequest;
import com.audit.system.auth.dto.RegisterRequest;
import com.audit.system.auth.service.AuthService;
import com.audit.system.user.dto.UserResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request){
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request){
        return ResponseEntity.ok(authService.login(request));
    }
    @GetMapping("/me")
    public ResponseEntity<CurrentUserResponse> me(Authentication authentication){
        String name = authentication.getName();
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(role -> role.replace("ROLE_", ""))
                .toList();
        return ResponseEntity.ok(new CurrentUserResponse(name, roles));
    }
}
