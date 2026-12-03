package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "services", indexes = {
        @Index(name = "idx_service_team", columnList = "team_id"),
        @Index(name = "idx_service_active_health", columnList = "is_active,last_health_status")
})
public class Services {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String name;

    private String description;

    @Column(name = "base_url")
    private String baseUrl;

    @Column(name = "health_check_path", length = 300)
    private String healthCheckPath = "/";

    @Enumerated(EnumType.STRING)
    @Column(name = "last_health_status", length = 20)
    private ServiceHealthStatus lastHealthStatus = ServiceHealthStatus.UNKNOWN;

    @Column(name = "last_health_check_at")
    private LocalDateTime lastHealthCheckAt;

    @Column(name = "last_successful_health_check_at")
    private LocalDateTime lastSuccessfulHealthCheckAt;

    @Column(name = "health_response_time_ms")
    private Long healthResponseTimeMs;

    @Column(name = "last_health_error", length = 500)
    private String lastHealthError;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getHealthCheckPath() { return healthCheckPath; }
    public void setHealthCheckPath(String healthCheckPath) { this.healthCheckPath = healthCheckPath; }
    public ServiceHealthStatus getLastHealthStatus() { return lastHealthStatus; }
    public void setLastHealthStatus(ServiceHealthStatus lastHealthStatus) { this.lastHealthStatus = lastHealthStatus; }
    public LocalDateTime getLastHealthCheckAt() { return lastHealthCheckAt; }
    public void setLastHealthCheckAt(LocalDateTime lastHealthCheckAt) { this.lastHealthCheckAt = lastHealthCheckAt; }
    public LocalDateTime getLastSuccessfulHealthCheckAt() { return lastSuccessfulHealthCheckAt; }
    public void setLastSuccessfulHealthCheckAt(LocalDateTime lastSuccessfulHealthCheckAt) { this.lastSuccessfulHealthCheckAt = lastSuccessfulHealthCheckAt; }
    public Long getHealthResponseTimeMs() { return healthResponseTimeMs; }
    public void setHealthResponseTimeMs(Long healthResponseTimeMs) { this.healthResponseTimeMs = healthResponseTimeMs; }
    public String getLastHealthError() { return lastHealthError; }
    public void setLastHealthError(String lastHealthError) { this.lastHealthError = lastHealthError; }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public Team getTeam() {
        return team;
    }

    public void setTeam(Team team) {
        this.team = team;
    }
}

