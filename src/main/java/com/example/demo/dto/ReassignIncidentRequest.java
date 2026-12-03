package com.example.demo.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ReassignIncidentRequest(@NotNull UUID userId) {}
