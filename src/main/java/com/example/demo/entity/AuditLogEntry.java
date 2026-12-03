package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "audit_log", indexes = {
        @Index(name = "idx_audit_created_at", columnList = "created_at"),
        @Index(name = "idx_audit_actor", columnList = "actor_email"),
        @Index(name = "idx_audit_action", columnList = "action_type")
})
public class AuditLogEntry {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;
    @Column(name = "actor_email", nullable = false, updatable = false, length = 320)
    private String actorEmail;
    @Column(name = "action_type", nullable = false, updatable = false, length = 80)
    private String actionType;
    @Column(name = "entity_type", nullable = false, updatable = false, length = 80)
    private String entityType;
    @Column(name = "entity_id", updatable = false, length = 100)
    private String entityId;
    @Column(nullable = false, updatable = false, length = 1000)
    private String description;
    @Column(name = "safe_metadata", updatable = false, columnDefinition = "TEXT")
    private String safeMetadata;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected AuditLogEntry() {}
    public AuditLogEntry(UUID actorUserId, String actorEmail, String actionType, String entityType,
                         String entityId, String description, String safeMetadata) {
        this.actorUserId = actorUserId;
        this.actorEmail = actorEmail;
        this.actionType = actionType;
        this.entityType = entityType;
        this.entityId = entityId;
        this.description = description;
        this.safeMetadata = safeMetadata;
    }
    @PrePersist void beforeInsert() { if (createdAt == null) createdAt = LocalDateTime.now(); }
    public UUID getId() { return id; }
    public UUID getActorUserId() { return actorUserId; }
    public String getActorEmail() { return actorEmail; }
    public String getActionType() { return actionType; }
    public String getEntityType() { return entityType; }
    public String getEntityId() { return entityId; }
    public String getDescription() { return description; }
    public String getSafeMetadata() { return safeMetadata; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
