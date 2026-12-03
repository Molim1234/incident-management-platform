package com.example.demo.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@PreAuthorize("hasRole('USER')")
public class UserPagesController {

    @GetMapping("/user/dashboard")
    public String dashboard() {
        return "user-dashboard";
    }

    @GetMapping("/user/incoming")
    public String incoming() {
        return "user-incoming";
    }

    @GetMapping("/user/active")
    public String active() {
        return "user-active";
    }

    @GetMapping("/user/resolved")
    public String resolved() {
        return "user-resolved";
    }

    @GetMapping("/user/profile")
    public String profile() {
        return "user-profile";
    }
}
