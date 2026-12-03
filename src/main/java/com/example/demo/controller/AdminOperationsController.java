package com.example.demo.controller;

import com.example.demo.dto.HealthCheckConfigRequest;
import com.example.demo.dto.ReassignIncidentRequest;
import com.example.demo.dto.CreateService;
import com.example.demo.dto.CreateTeam;
import com.example.demo.dto.CreateUser;
import com.example.demo.dto.UpdateService;
import com.example.demo.dto.SetUserRoleRequest;
import com.example.demo.dto.SetUserPasswordRequest;
import com.example.demo.dto.SetServiceActiveRequest;
import com.example.demo.dto.UpdateTeam;
import com.example.demo.dto.HealthCheckTargetRequest;
import com.example.demo.entity.IncidentStatus;
import com.example.demo.service.AdminOperationsService;
import com.example.demo.service.AuditLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminOperationsController {
    private final AdminOperationsService admin;
    private final AuditLogService audit;

    @GetMapping("/overview")
    public Map<String,Object> overview(@RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) {
        return admin.overview(start(from), end(to));
    }

    @GetMapping("/incidents")
    public Page<?> incidents(@RequestParam(required=false) String q,
            @RequestParam(required=false) IncidentStatus status,
            @RequestParam(required=false) UUID serviceId, @RequestParam(required=false) UUID teamId,
            @RequestParam(required=false) UUID userId, @RequestParam(required=false) Integer level,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required=false) Boolean assigned, @RequestParam(required=false) Boolean overdue,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
            @RequestParam(defaultValue="createdAt") String sort, @RequestParam(defaultValue="desc") String direction) {
        return admin.searchIncidents(q,status,serviceId,teamId,userId,level,start(from),end(to),assigned,overdue,page,size,sort,direction);
    }

    @GetMapping("/incidents/{id}") public Object incident(@PathVariable UUID id) { return admin.getIncident(id); }
    @PostMapping("/incidents/{id}/reassign") public Object reassign(@PathVariable UUID id,@Valid @RequestBody ReassignIncidentRequest request,Authentication actor) { return admin.reassign(id,request.userId(),actor); }
    @PostMapping("/incidents/{id}/escalate") public Object escalate(@PathVariable UUID id,Authentication actor) { return admin.escalate(id,actor); }

    @GetMapping("/analytics") public Map<String,Object> analytics(
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) {
        return admin.analytics(start(from),end(to));
    }
    @GetMapping("/teams/performance") public Object teams() { return admin.teamPerformance(); }
    @GetMapping("/users/performance") public Object users() { return admin.userPerformance(); }
    @GetMapping("/teams/{id}") public Object team(@PathVariable UUID id) { return admin.teamDetails(id); }
    @GetMapping("/services") public Object services() { return admin.services(); }
    @GetMapping("/services/{id}") public Object service(@PathVariable UUID id) { return admin.serviceDetails(id); }
    @GetMapping("/configuration") public Object configuration() { return admin.configuration(); }
    @PostMapping("/teams") public Object createTeam(@Valid @RequestBody CreateTeam request,Authentication actor) { return admin.createTeam(request,actor); }
    @DeleteMapping("/teams/{id}") public void deleteTeam(@PathVariable UUID id,Authentication actor) { admin.deleteTeam(id,actor); }
    @PutMapping("/teams/{id}") public Object updateTeam(@PathVariable UUID id,@Valid @RequestBody UpdateTeam request,Authentication actor) { return admin.updateTeam(id,request,actor); }
    @PostMapping("/services") public Object createService(@Valid @RequestBody CreateService request,Authentication actor) { return admin.createService(request,actor); }
    @PutMapping("/services/{id}") public void updateService(@PathVariable UUID id,@Valid @RequestBody UpdateService request,Authentication actor) { admin.updateService(id,request,actor); }
    @DeleteMapping("/services/{id}") public void deleteService(@PathVariable UUID id,Authentication actor) { admin.deleteService(id,actor); }
    @PatchMapping("/services/{id}/active") public void serviceActive(@PathVariable UUID id,@Valid @RequestBody SetServiceActiveRequest request,Authentication actor) { admin.setServiceActive(id,request.active(),actor); }
    @PostMapping("/users") public Object createUser(@Valid @RequestBody CreateUser request,Authentication actor) { return admin.createUser(request,actor); }
    @PatchMapping("/users/{id}/role") public void userRole(@PathVariable UUID id,@Valid @RequestBody SetUserRoleRequest request,Authentication actor) { admin.setUserRole(id,request,actor); }
    @PatchMapping("/users/{id}/password") public void userPassword(@PathVariable UUID id,@Valid @RequestBody SetUserPasswordRequest request,Authentication actor) { admin.setUserPassword(id,request,actor); }
    @DeleteMapping("/users/{id}") public void deleteUser(@PathVariable UUID id,Authentication actor) { admin.deleteUser(id,actor); }
    @PostMapping("/services/{id}/health-check") @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.ACCEPTED) public Object check(@PathVariable UUID id,Authentication actor) { return admin.healthCheck(id,actor); }
    @PutMapping("/services/{id}/health-check") public void healthPath(@PathVariable UUID id,@Valid @RequestBody HealthCheckConfigRequest request,Authentication actor) { admin.updateHealthPath(id,request.healthCheckPath(),actor); }
    @PutMapping("/services/{id}/health-target") public void healthTarget(@PathVariable UUID id,@Valid @RequestBody HealthCheckTargetRequest request,Authentication actor) { admin.updateHealthTarget(id,request.baseUrl(),request.healthCheckPath(),actor); }
    @GetMapping("/audit") public Page<?> audit(@RequestParam(required=false) String actor,
            @RequestParam(required=false) String action,@RequestParam(required=false) String entityType,
            @RequestParam(required=false) String q,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="50") int size) {
        return audit.search(actor,action,entityType,q,start(from),end(to),page,size);
    }

    private LocalDateTime start(LocalDate date) { return date == null ? null : date.atStartOfDay(); }
    private LocalDateTime end(LocalDate date) { return date == null ? null : date.plusDays(1).atStartOfDay().minusNanos(1); }
}
