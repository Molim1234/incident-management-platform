package com.example.demo.service;

import com.example.demo.entity.*;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class EscalationService {

    private final IncidentRepository incidentRepository;
    private final IncidentEventRepository incidentEventRepository;

    @Scheduled(fixedRate = 30000)
    @Transactional
    public void checkIncidentsForEscalation() {
        LocalDateTime now = LocalDateTime.now();
        log.info("Automatic escalation check started at {}", now);

        var incidents = incidentRepository.findOverdueIncidentsForEscalationForUpdate(
                IncidentStatus.OPEN,
                now
        );
        log.info("Automatic escalation check found {} overdue open incident(s)", incidents.size());

        for (Incident incident : incidents) {
            log.info("Processing overdue incident {}: status={}, level={}, assignee={}, nextEscalationAt={}",
                    incident.getId(), incident.getStatus(), incident.getCurrentEscalationLevel(),
                    incident.getAssignedUser() == null ? null : incident.getAssignedUser().getId(),
                    incident.getNextEscalationAt());
            try {
                advanceToNextLevel(incident, now, "Acknowledgement deadline expired");
            } catch (RuntimeException exception) {
                log.error("Automatic escalation failed for incident {} at level {}", incident.getId(),
                        incident.getCurrentEscalationLevel(), exception);
                throw exception;
            }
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
            log.warn("Incident {} has no escalation policy; exhausting escalation", incident.getId());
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
            log.info("Incident {} has no eligible level after {}; exhausting escalation",
                    incident.getId(), currentLevel);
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
        log.info("Incident {} advancing to level {} and user {} ({}); followingLevel={}, nextEscalationAt={}",
                incident.getId(), nextLevel.getLevel(), nextLevel.getUser().getId(),
                nextLevel.getUser().getEmail(), followingLevel == null ? null : followingLevel.getLevel(),
                incident.getNextEscalationAt());

        IncidentEvent event = new IncidentEvent(
                incident,
                IncidentEventType.ESCALATED,
                cause + "; reassigned to " + nextLevel.getUser().getFirstName()
                        + " " + nextLevel.getUser().getLastName()
                        + " (level " + nextLevel.getLevel() + ")"
        );
        incident.addEvent(event);
        incidentEventRepository.saveAndFlush(event);
        incidentRepository.saveAndFlush(incident);
        log.info("Incident {} escalation changes flushed at level {} to user {}", incident.getId(),
                incident.getCurrentEscalationLevel(), incident.getAssignedUser().getId());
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
        incidentEventRepository.saveAndFlush(event);
        incidentRepository.saveAndFlush(incident);
        log.info("Incident {} escalation exhaustion changes flushed", incident.getId());
    }
}
