package com.example.demo.controller;

import com.example.demo.dto.AuthResponse;
import com.example.demo.dto.BootstrapRequest;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RefreshTokenRequest;
import com.example.demo.service.AuthService;
import com.example.demo.service.AuditLogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;
    private final AuditLogService auditLogService;

    public AuthController(AuthService authService,AuditLogService auditLogService) {
        this.authService = authService;
        this.auditLogService=auditLogService;
    }

    @PostMapping("/bootstrap")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse bootstrap(@Valid @RequestBody BootstrapRequest request) {
        return authService.bootstrap(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response=authService.login(request);
        auditLogService.record(null,request.getEmail(),"LOGIN","SESSION",null,"User signed in through the API",null);
        return response;
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request.getRefreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshTokenRequest request) {
        String email=authService.logout(request.getRefreshToken());
        if(email!=null) auditLogService.record(null,email,"LOGOUT","SESSION",null,"User signed out through the API",null);
    }
}
