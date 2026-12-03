package com.example.demo.controller;

import com.example.demo.dto.RejectIncidentRequest;
import com.example.demo.dto.UserDashboardResponse;
import com.example.demo.dto.UserIncidentResponse;
import com.example.demo.dto.UserIncidentView;
import com.example.demo.dto.UserProfileResponse;
import com.example.demo.service.UserIncidentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/user")
@PreAuthorize("hasRole('USER')")
public class UserIncidentController {

    private final UserIncidentService userIncidentService;

    @GetMapping("/dashboard")
    public UserDashboardResponse dashboard(Authentication authentication) {
        return userIncidentService.getDashboard(authentication.getName());
    }

    @GetMapping("/incidents")
    public List<UserIncidentResponse> incidents(
            @RequestParam(defaultValue = "ACTIVE") UserIncidentView view,
            Authentication authentication) {
        return userIncidentService.getIncidents(authentication.getName(), view);
    }

    @GetMapping("/incidents/{incidentId}")
    public UserIncidentResponse incident(@PathVariable UUID incidentId, Authentication authentication) {
        return userIncidentService.getIncident(authentication.getName(), incidentId);
    }

    @PostMapping("/incidents/{incidentId}/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acknowledge(@PathVariable UUID incidentId, Authentication authentication) {
        userIncidentService.acknowledge(authentication.getName(), incidentId);
    }

    @PostMapping("/incidents/{incidentId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable UUID incidentId, @Valid @RequestBody RejectIncidentRequest request,
                       Authentication authentication) {
        userIncidentService.reject(authentication.getName(), incidentId, request);
    }

    @PostMapping("/incidents/{incidentId}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resolve(@PathVariable UUID incidentId, Authentication authentication) {
        userIncidentService.resolve(authentication.getName(), incidentId);
    }

    @GetMapping("/profile")
    public UserProfileResponse profile(Authentication authentication) {
        return userIncidentService.getProfile(authentication.getName());
    }
}
