package com.example.demo.dto;

import java.util.List;

public record UserDashboardResponse(
        long myAssignedIncidents,
        long incomingIncidents,
        long myAcknowledgedIncidents,
        long myResolvedIncidents,
        List<UserIncidentResponse> recentIncidents
) {
}
