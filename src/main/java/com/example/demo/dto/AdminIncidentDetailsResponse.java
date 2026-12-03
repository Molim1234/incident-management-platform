package com.example.demo.dto;

import java.util.List;

public record AdminIncidentDetailsResponse(AdminIncidentResponse incident, List<AlertResponse> alerts,
        List<IncidentEventResponse> timeline, List<UserResponse> eligibleUsers) {}
