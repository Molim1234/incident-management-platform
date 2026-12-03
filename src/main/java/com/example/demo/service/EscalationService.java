package com.example.demo.service;

import com.example.demo.entity.*;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EscalationService {

    private final IncidentRepository incidentRepository;
    private final IncidentEventRepository incidentEventRepository;

    @Scheduled(fixedRate = 30000)
    @Transactional
    public void checkIncidentsForEscalation() {
        LocalDateTime now = LocalDateTime.now();

        var incidents = incidentRepository.findOverdueIncidentsForEscalationForUpdate(
                IncidentStatus.OPEN,
                now
        );

        for (Incident incident : incidents) {
            advanceToNextLevel(incident, now, "Acknowledgement deadline expired");
        }
    }

    @Transactional
    public void rejectIncident(Incident incident, User rejectedBy, String reason, LocalDateTime now) {
        IncidentEvent rejectedEvent = new IncidentEvent(
                incident,
                IncidentEventType.REJECTED,
                "Rejected by " + rejectedBy.getFirstName() + " " + rejectedBy.getLastName()
                        + ": " + reason
        );
        rejectedEvent.setActorUserId(rejectedBy.getId());
        incident.addEvent(rejectedEvent);
        incidentEventRepository.save(rejectedEvent);
        advanceToNextLevel(incident, now, "Rejected by " + rejectedBy.getFirstName()
                + " " + rejectedBy.getLastName());
    }

    @Transactional
    public void escalateManually(Incident incident, String actorEmail, LocalDateTime now) {
        if (incident.getStatus() != IncidentStatus.OPEN) {
            throw new com.example.demo.exception.ConflictException("Only open incidents can be escalated");
        }
        if (incident.getAssignedUser() == null && incident.getCurrentEscalationLevel() != null
                && incident.getCurrentEscalationLevel() > 0) {
            throw new com.example.demo.exception.ConflictException("Escalation policy has already been exhausted");
        }
        var lastManualEscalation=incidentEventRepository.findFirstByIncident_IdAndEventTypeOrderByCreatedAtDesc(
                incident.getId(),IncidentEventType.ESCALATED);
        if (lastManualEscalation.isPresent()
                && lastManualEscalation.get().getDescription().startsWith("Manually escalated by ")
                && lastManualEscalation.get().getCreatedAt()!=null
                && lastManualEscalation.get().getCreatedAt().isAfter(now.minusSeconds(10))) {
            throw new com.example.demo.exception.ConflictException("A manual escalation was just applied to this incident");
        }
        advanceToNextLevel(incident, now, "Manually escalated by " + actorEmail);
    }

    private void advanceToNextLevel(Incident incident, LocalDateTime now, String cause) {
        var policy = incident.getService().getTeam().getEscalationPolicy();
        if (policy == null) {
            exhaustEscalation(incident, cause + "; no escalation policy is configured");
            return;
        }

        var levels = policy.getLevels();
        int currentLevel = incident.getCurrentEscalationLevel() == null
                ? 0 : incident.getCurrentEscalationLevel();
        UUID previousAssigneeId = incident.getAssignedUser() == null
                ? null : incident.getAssignedUser().getId();

        var nextLevel = levels.stream()
                .filter(level -> level.getLevel() > currentLevel)
                .filter(level -> previousAssigneeId == null
                        || !previousAssigneeId.equals(level.getUser().getId()))
                .min(Comparator.comparingInt(EscalationLevel::getLevel))
                .orElse(null);

        if (nextLevel == null) {
            exhaustEscalation(incident, cause + "; no further eligible escalation level is configured");
            return;
        }

        var followingLevel = levels.stream()
                .filter(level -> level.getLevel() > nextLevel.getLevel())
                .filter(level -> !nextLevel.getUser().getId().equals(level.getUser().getId()))
                .min(Comparator.comparingInt(EscalationLevel::getLevel))
                .orElse(null);

        incident.setCurrentEscalationLevel(nextLevel.getLevel());
        incident.setAssignedUser(nextLevel.getUser());
        incident.setNextEscalationAt(followingLevel == null
                ? null : now.plusMinutes(nextLevel.getTimeoutMinutes()));

        IncidentEvent event = new IncidentEvent(
                incident,
                IncidentEventType.ESCALATED,
                cause + "; reassigned to " + nextLevel.getUser().getFirstName()
                        + " " + nextLevel.getUser().getLastName()
                        + " (level " + nextLevel.getLevel() + ")"
        );
        incident.addEvent(event);
        incidentEventRepository.save(event);
        incidentRepository.save(incident);
    }

    private void exhaustEscalation(Incident incident, String description) {
        incident.setAssignedUser(null);
        incident.setNextEscalationAt(null);
        IncidentEvent event = new IncidentEvent(
                incident,
                IncidentEventType.ESCALATION_EXHAUSTED,
                description
        );
        incident.addEvent(event);
        incidentEventRepository.save(event);
        incidentRepository.save(incident);
    }
}
