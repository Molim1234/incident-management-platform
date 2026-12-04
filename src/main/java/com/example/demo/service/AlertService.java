package com.example.demo.service;

import com.example.demo.dto.AlertResponse;
import com.example.demo.dto.CreateAlert;
import com.example.demo.entity.*;
import com.example.demo.mapper.AlertMapper;
import com.example.demo.repository.AlertRepository;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.ServiceRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class AlertService {

    private final AlertRepository alertRepository;
    private final AlertMapper alertMapper;
    private final ServiceRepository serviceRepository;
    private final IncidentRepository incidentRepository;
    private final IncidentEventRepository incidentEventRepository;

    public AlertService(AlertRepository alertRepository, AlertMapper alertMapper, ServiceRepository serviceRepository, IncidentRepository incidentRepository, IncidentEventRepository incidentEventRepository) {
        this.alertRepository = alertRepository;
        this.alertMapper = alertMapper;
        this.serviceRepository = serviceRepository;
        this.incidentRepository = incidentRepository;
        this.incidentEventRepository = incidentEventRepository;
    }

    @Transactional
    public AlertResponse addAlert(CreateAlert createAlert) {
        var alert = alertMapper.toAlert(createAlert);

        var service = serviceRepository.findByIdForUpdate(createAlert.getServiceId())
                .orElseThrow(() -> new NoSuchElementException("Service not found"));

        alert.setService(service);

        var optionalIncident = incidentRepository.findActiveIncidentByServiceAndErrorForUpdate(
                service.getId(),
                createAlert.getErrorCode(),
                List.of(IncidentStatus.OPEN, IncidentStatus.ACKNOWLEDGED)
        );

        Incident incident;
        if (optionalIncident.isEmpty()) {
            incident = new Incident();
            incident.setErrorCode(alert.getErrorCode());
            incident.setService(service);
            incident.setDescription(alert.getMessage());

            var levels = service.getTeam().getEscalationPolicy().getLevels();
            User firstLevelUser = null;
            for (EscalationLevel level : levels) {
                if (level.getLevel() == 1) {
                    firstLevelUser = level.getUser();
                    break;
                }
            }

            if (firstLevelUser == null) {
                throw new NoSuchElementException("Didnt find the user with level 1");
            }

            incident.setAssignedUser(firstLevelUser);
            incident.setCurrentEscalationLevel(1);


            UUID firstLevelUserId = firstLevelUser.getId();
            boolean hasNextLevel = levels.stream()
                    .filter(level -> level.getLevel() > 1)
                    .anyMatch(level -> !level.getUser().getId().equals(firstLevelUserId));
            if (hasNextLevel) {
                EscalationLevel firstLevel = levels.stream()
                        .filter(level -> level.getLevel() == 1)
                        .findFirst()
                        .orElseThrow();
                incident.setNextEscalationAt(
                        LocalDateTime.now().plusMinutes(firstLevel.getTimeoutMinutes())
                );
            }

            incidentRepository.save(incident);

            IncidentEvent createdEvent = new IncidentEvent(
                    incident,
                    IncidentEventType.CREATED,
                    alert.getMessage()
            );
            incident.addEvent(createdEvent);
            incidentEventRepository.save(createdEvent);

            IncidentEvent assignedEvent = new IncidentEvent(
                    incident,
                    IncidentEventType.ASSIGNED,
                    "Incident assigned to " + firstLevelUser.getFirstName() + " " + firstLevelUser.getLastName()
            );
            incident.addEvent(assignedEvent);
            incidentEventRepository.save(assignedEvent);
        } else {
            incident = optionalIncident.get();

            IncidentEvent alertAddedEvent = new IncidentEvent(
                    incident,
                    IncidentEventType.ALERT_ADDED,
                    alert.getMessage()
            );
            incident.addEvent(alertAddedEvent);
            incidentEventRepository.save(alertAddedEvent);
        }

        incident.addAlert(alert);
        var savedAlert = alertRepository.save(alert);

        return alertMapper.toAlertResponse(savedAlert);
    }
}
