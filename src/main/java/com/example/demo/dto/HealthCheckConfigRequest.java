package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record HealthCheckConfigRequest(@NotBlank @Size(max = 300) String healthCheckPath) {}
