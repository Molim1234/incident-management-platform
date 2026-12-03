package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RejectIncidentRequest {
    @NotBlank(message = "A rejection reason is required")
    @Size(max = 2000, message = "The rejection reason must be at most 2000 characters")
    private String reason;

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
