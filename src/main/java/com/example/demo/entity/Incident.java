package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "incidents", indexes = {
        @Index(name = "idx_incident_created_at", columnList = "created_at"),
        @Index(name = "idx_incident_status_created", columnList = "status,created_at"),
        @Index(name = "idx_incident_service_status", columnList = "service_id,status"),
        @Index(name = "idx_incident_assignee_status", columnList = "assigned_user_id,status"),
        @Index(name = "idx_incident_escalation_due", columnList = "status,next_escalation_at")
})
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String errorCode;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentStatus status = IncidentStatus.OPEN;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private LocalDateTime resolvedAt;

    private Integer currentEscalationLevel;

    private LocalDateTime nextEscalationAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private Services service;

    @OneToMany(mappedBy = "incident")
    private List<Alert> alerts = new ArrayList<>();

    @OneToMany(mappedBy = "incident")
    private List<IncidentEvent> events = new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_user_id")
    private User assignedUser;


    public void addAlert(Alert alert) {
        if (alert == null) {
            return;
        }

        if (!alerts.contains(alert)) {
            alerts.add(alert);
            alert.setIncident(this);
        }
    }

    public void addEvent(IncidentEvent event) {
        if (event == null) {
            return;
        }

        if (!events.contains(event)) {
            events.add(event);
        }

        event.setIncident(this);
    }

    public Incident() {
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public IncidentStatus getStatus() {
        return status;
    }

    public void setStatus(IncidentStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(LocalDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public Integer getCurrentEscalationLevel() {
        return currentEscalationLevel;
    }

    public void setCurrentEscalationLevel(Integer currentEscalationLevel) {
        this.currentEscalationLevel = currentEscalationLevel;
    }

    public LocalDateTime getNextEscalationAt() {
        return nextEscalationAt;
    }

    public void setNextEscalationAt(LocalDateTime nextEscalationAt) {
        this.nextEscalationAt = nextEscalationAt;
    }

    public Services getService() {
        return service;
    }

    public void setService(Services service) {
        this.service = service;
    }

    public List<Alert> getAlerts() {
        return alerts;
    }

    public void setAlerts(List<Alert> alerts) {
        this.alerts = alerts;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public User getAssignedUser() {
        return assignedUser;
    }

    public void setAssignedUser(User assignedUser) {
        this.assignedUser = assignedUser;
    }
}
