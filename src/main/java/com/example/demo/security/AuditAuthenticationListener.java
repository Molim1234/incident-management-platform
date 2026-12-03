package com.example.demo.security;

import com.example.demo.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.authentication.event.LogoutSuccessEvent;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuditAuthenticationListener {
    private final AuditLogService auditLogService;

    @EventListener
    public void onLogin(InteractiveAuthenticationSuccessEvent event) {
        auditLogService.record(null, event.getAuthentication().getName(), "LOGIN", "SESSION", null,
                "User signed in", null);
    }

    @EventListener
    public void onLogout(LogoutSuccessEvent event) {
        auditLogService.record(null, event.getAuthentication().getName(), "LOGOUT", "SESSION", null,
                "User signed out", null);
    }
}
