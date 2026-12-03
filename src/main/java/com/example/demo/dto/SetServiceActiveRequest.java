package com.example.demo.dto;

import jakarta.validation.constraints.NotNull;

public record SetServiceActiveRequest(@NotNull Boolean active) {}
