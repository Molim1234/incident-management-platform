package com.example.demo.dto;

import java.util.UUID;

public record UserProfileResponse(UUID id, String firstName, String lastName, String email, String teamName) {
}
