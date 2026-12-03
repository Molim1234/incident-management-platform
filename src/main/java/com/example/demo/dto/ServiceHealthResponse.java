
package com.example.demo.dto;

import com.example.demo.entity.ServiceHealthStatus;

import java.util.UUID;
import java.time.LocalDateTime;

public class ServiceHealthResponse {

    private UUID serviceId;
    private String serviceName;
    private ServiceHealthStatus healthStatus;
    private long activeIncidents;
    private LocalDateTime lastCheckAt;
    private LocalDateTime lastSuccessfulCheckAt;
    private Long responseTimeMs;
    private String lastError;

    public ServiceHealthResponse() {
    }

    public ServiceHealthResponse(UUID serviceId, String serviceName,
                                 ServiceHealthStatus healthStatus, long activeIncidents) {
        this.serviceId = serviceId;
        this.serviceName = serviceName;
        this.healthStatus = healthStatus;
        this.activeIncidents = activeIncidents;
    }

    public ServiceHealthResponse(UUID serviceId, String serviceName, ServiceHealthStatus healthStatus,
                                 long activeIncidents, LocalDateTime lastCheckAt,
                                 LocalDateTime lastSuccessfulCheckAt, Long responseTimeMs, String lastError) {
        this(serviceId, serviceName, healthStatus, activeIncidents);
        this.lastCheckAt = lastCheckAt;
        this.lastSuccessfulCheckAt = lastSuccessfulCheckAt;
        this.responseTimeMs = responseTimeMs;
        this.lastError = lastError;
    }

    public UUID getServiceId() {
        return serviceId;
    }

    public void setServiceId(UUID serviceId) {
        this.serviceId = serviceId;
    }

    public String getServiceName() {
        return serviceName;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }

    public ServiceHealthStatus getHealthStatus() {
        return healthStatus;
    }

    public void setHealthStatus(ServiceHealthStatus healthStatus) {
        this.healthStatus = healthStatus;
    }

    public long getActiveIncidents() {
        return activeIncidents;
    }

    public void setActiveIncidents(long activeIncidents) {
        this.activeIncidents = activeIncidents;
    }
    public LocalDateTime getLastCheckAt() { return lastCheckAt; }
    public LocalDateTime getLastSuccessfulCheckAt() { return lastSuccessfulCheckAt; }
    public Long getResponseTimeMs() { return responseTimeMs; }
    public String getLastError() { return lastError; }
}
