package com.example.demo.dto;

import jakarta.validation.constraints.Size;

public record HealthCheckTargetRequest(@Size(max=1000) String baseUrl, @Size(max=300) String healthCheckPath) {}
