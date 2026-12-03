package com.example.demo.controller;

import com.example.demo.dto.AssignIncident;
import com.example.demo.dto.IncidentEventResponse;
import com.example.demo.dto.IncidentResponse;
import com.example.demo.service.IncidentEventService;
import com.example.demo.service.IncidentService;
import com.example.demo.service.AuditLogService;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {
    private final IncidentService incidentService;
    private final IncidentEventService incidentEventService;
    private final AuditLogService auditLogService;

    public IncidentController(IncidentService incidentService, IncidentEventService incidentEventService, AuditLogService auditLogService) {
        this.incidentService = incidentService;
        this.incidentEventService = incidentEventService;
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<IncidentResponse> getAllIncidents() {
        return incidentService.getAllIncidents();
    }

    @GetMapping("/{uuid}")
    @PreAuthorize("@incidentAccess.canAccessIncident(authentication, #p0)")
    public IncidentResponse getIncident(@PathVariable UUID uuid) {
        return incidentService.getIncident(uuid);
    }

    @GetMapping("/{uuid}/events")
    @PreAuthorize("@incidentAccess.canAccessIncident(authentication, #p0)")
    public List<IncidentEventResponse> getIncidentEvents(@PathVariable UUID uuid) {
        return incidentEventService.getIncidentEvents(uuid);
    }

    @PatchMapping("/{uuid}/acknowledge")
    @PreAuthorize("@incidentAccess.canAccessIncident(authentication, #p0)")
    public IncidentResponse setAcknowledge(@PathVariable UUID uuid, Authentication actor) {
        return incidentService.setAcknowledge(uuid,actor.getName());
    }

    @PatchMapping("/{uuid}/resolve")
    @PreAuthorize("@incidentAccess.canAccessIncident(authentication, #p0)")
    public IncidentResponse setResolved(@PathVariable UUID uuid, Authentication actor) {
        return incidentService.setResolved(uuid,actor.getName());
    }

    @PatchMapping("/{uuid}/assign")
    @PreAuthorize("hasRole('ADMIN')")
    public IncidentResponse assignIncident(
            @RequestBody @Valid AssignIncident assignIncident,
            @PathVariable UUID uuid,
            Authentication actor
    ) {
        var response=incidentService.assignIncident(assignIncident, uuid, actor.getName());
        auditLogService.record(actor,"INCIDENT_REASSIGNED","INCIDENT",uuid.toString(),"Incident manually reassigned",null);
        return response;
    }

    @GetMapping("/assigned/{userId}")
    @PreAuthorize("@incidentAccess.canAccessUserIncidents(authentication, #p0)")
    public List<IncidentResponse> getIncidentsByUser(@PathVariable UUID userId) {
        return incidentService.getIncidentsByUser(userId);
    }

    @GetMapping("/assigned/{userId}/active")
    @PreAuthorize("@incidentAccess.canAccessUserIncidents(authentication, #p0)")
    public List<IncidentResponse> getActiveIncidentsByUser(@PathVariable UUID userId) {
        return incidentService.getActiveIncidentsByUser(userId);
    }
}
