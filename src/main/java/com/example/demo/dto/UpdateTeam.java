package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateTeam(@NotBlank @Size(min=2,max=100) String name) {}
