package com.example.demo.dto;

import com.example.demo.entity.IncidentStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record UserIncidentResponse(
        UUID id,
        String description,
        String errorCode,
        IncidentStatus status,
        LocalDateTime createdAt,
        LocalDateTime resolvedAt,
        LocalDateTime nextEscalationAt,
        long acknowledgementSecondsRemaining,
        Integer currentEscalationLevel,
        String serviceName,
        String teamName,
        String assignedUserName,
        List<IncidentEventResponse> events
) {
}
