package com.example.demo.controller;

import org.springframework.stereotype.Controller;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class BrowserAuthController {

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/access-denied")
    public String accessDenied(Authentication authentication, Model model) {
        String dashboardPath = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_USER".equals(authority.getAuthority()))
                ? "/user/dashboard" : "/dashboard";
        model.addAttribute("accessHome", dashboardPath);
        return "access-denied";
    }
}
