package com.example.demo.controller;

import com.example.demo.dto.CreateUser;
import com.example.demo.dto.SetUserPasswordRequest;
import com.example.demo.dto.SetUserRoleRequest;
import com.example.demo.dto.UserResponse;
import com.example.demo.service.UserService;
import com.example.demo.service.AuditLogService;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;
    private final AuditLogService auditLogService;

    public UserController(UserService userService, AuditLogService auditLogService) {
        this.userService = userService;
        this.auditLogService = auditLogService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse createUser(@RequestBody @Valid CreateUser createUser, Authentication actor) {
        UserResponse created=userService.createUser(createUser);
        auditLogService.record(actor,"USER_CREATED","USER",created.getId().toString(),"User created: "+created.getEmail(),null);
        return created;
    }

    @GetMapping
    public List<UserResponse> getAllUsers() { return userService.getAllUsers(); }

    @GetMapping("/{uuid}")
    public UserResponse getUser(@PathVariable UUID uuid) { return userService.getUser(uuid); }

    @GetMapping("/team/{uuid}")
    public List<UserResponse> getUsersByTeam(@PathVariable UUID uuid) {
        return userService.getUsersByTeam(uuid);
    }

    @PatchMapping("/{uuid}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setUserPassword(@PathVariable UUID uuid, @RequestBody @Valid SetUserPasswordRequest request, Authentication actor) {
        userService.setUserPassword(uuid, request.getPassword());
        auditLogService.record(actor,"USER_PASSWORD_RESET","USER",uuid.toString(),"User password reset",null);
    }

    @PatchMapping("/{uuid}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setUserRole(@PathVariable UUID uuid, @RequestBody @Valid SetUserRoleRequest request, Authentication actor) {
        userService.setUserRole(uuid, request.getRole());
        auditLogService.record(actor,"USER_ROLE_CHANGED","USER",uuid.toString(),"User role changed to "+request.getRole(),null);
    }

    @DeleteMapping("/{uuid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUser(@PathVariable UUID uuid, Authentication actor) {
        userService.deleteUser(uuid);
        auditLogService.record(actor,"USER_DELETED","USER",uuid.toString(),"User deleted",null);
    }
}
