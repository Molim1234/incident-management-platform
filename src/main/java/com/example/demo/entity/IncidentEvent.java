package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "incident_events", indexes = {
        @Index(name = "idx_event_incident_type_time", columnList = "incident_id,event_type,created_at"),
        @Index(name = "idx_event_actor_time", columnList = "actor_user_id,created_at")
})
public class IncidentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false)
    private IncidentEventType eventType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "actor_user_id") private UUID actorUserId;
    @Column(name = "previous_assignee_id") private UUID previousAssigneeId;
    @Column(name = "new_assignee_id") private UUID newAssigneeId;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public IncidentEvent() {
    }

    public IncidentEvent(Incident incident, IncidentEventType eventType, String description) {
        this.incident = incident;
        this.eventType = eventType;
        this.description = description;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Incident getIncident() {
        return incident;
    }

    public void setIncident(Incident incident) {
        this.incident = incident;
    }

    public IncidentEventType getEventType() {
        return eventType;
    }

    public void setEventType(IncidentEventType eventType) {
        this.eventType = eventType;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
    public UUID getActorUserId() { return actorUserId; }
    public void setActorUserId(UUID actorUserId) { this.actorUserId = actorUserId; }
    public UUID getPreviousAssigneeId() { return previousAssigneeId; }
    public void setPreviousAssigneeId(UUID previousAssigneeId) { this.previousAssigneeId = previousAssigneeId; }
    public UUID getNewAssigneeId() { return newAssigneeId; }
    public void setNewAssigneeId(UUID newAssigneeId) { this.newAssigneeId = newAssigneeId; }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
