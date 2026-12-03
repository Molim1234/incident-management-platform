package com.example.demo.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record AuditLogResponse(UUID id, UUID actorUserId, String actorEmail, String actionType,
        String entityType, String entityId, String description, String safeMetadata, LocalDateTime createdAt) {}
