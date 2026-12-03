package com.example.demo.dto;

import com.example.demo.entity.IncidentStatus;
import java.time.LocalDateTime;
import java.util.UUID;

public record AdminIncidentResponse(UUID id, String errorCode, String description, String serviceName,
        UUID serviceId, String teamName, UUID teamId, IncidentStatus status, String assignedUser,
        UUID assignedUserId, Integer escalationLevel, LocalDateTime createdAt, LocalDateTime updatedAt,
        LocalDateTime resolvedAt, LocalDateTime nextEscalationAt, boolean overdue) {}
