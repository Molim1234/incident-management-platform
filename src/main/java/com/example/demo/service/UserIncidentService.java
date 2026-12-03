package com.example.demo.service;

import com.example.demo.dto.IncidentEventResponse;
import com.example.demo.dto.RejectIncidentRequest;
import com.example.demo.dto.UserDashboardResponse;
import com.example.demo.dto.UserIncidentResponse;
import com.example.demo.dto.UserIncidentView;
import com.example.demo.dto.UserProfileResponse;
import com.example.demo.entity.Incident;
import com.example.demo.entity.IncidentStatus;
import com.example.demo.entity.User;
import com.example.demo.exception.ConflictException;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class UserIncidentService {

    private final UserRepository userRepository;
    private final IncidentRepository incidentRepository;
    private final IncidentEventRepository incidentEventRepository;
    private final IncidentService incidentService;

    @Transactional(readOnly = true)
    public UserDashboardResponse getDashboard(String email) {
        User user = findUser(email);
        var userId = user.getId();
        var teamId = user.getTeam().getId();
        long assigned = incidentRepository.countByAssignedUser_IdAndService_Team_Id(userId, teamId);
        long incoming = incidentRepository.countByAssignedUser_IdAndService_Team_IdAndStatus(
                userId, teamId, IncidentStatus.OPEN);
        long acknowledged = incidentRepository.countByAssignedUser_IdAndService_Team_IdAndStatus(
                userId, teamId, IncidentStatus.ACKNOWLEDGED);
        long resolved = incidentRepository.countByAssignedUser_IdAndService_Team_IdAndStatus(
                userId, teamId, IncidentStatus.RESOLVED);
        var recent = toResponses(incidentRepository.findTop5ByAssignedUser_IdAndService_Team_IdOrderByCreatedAtDesc(
                userId, teamId));
        return new UserDashboardResponse(assigned, incoming, acknowledged, resolved, recent);
    }

    @Transactional(readOnly = true)
    public List<UserIncidentResponse> getIncidents(String email, UserIncidentView view) {
        User user = findUser(email);
        var userId = user.getId();
        var teamId = user.getTeam().getId();
        var incidents = switch (view) {
            case INCOMING -> incidentRepository
                    .findAllByAssignedUser_IdAndService_Team_IdAndStatusOrderByCreatedAtDesc(
                            userId, teamId, IncidentStatus.OPEN);
            case ACTIVE -> incidentRepository
                    .findAllByAssignedUser_IdAndService_Team_IdAndStatusInOrderByCreatedAtDesc(
                            userId, teamId, List.of(IncidentStatus.OPEN, IncidentStatus.ACKNOWLEDGED));
            case RESOLVED -> incidentRepository
                    .findAllByAssignedUser_IdAndService_Team_IdAndStatusOrderByCreatedAtDesc(
                            userId, teamId, IncidentStatus.RESOLVED);
        };
        return toResponses(incidents);
    }

    @Transactional(readOnly = true)
    public UserIncidentResponse getIncident(String email, java.util.UUID incidentId) {
        User user = findUser(email);
        Incident incident = incidentRepository.findByIdAndAssignedUser_IdAndService_Team_Id(
                        incidentId, user.getId(), user.getTeam().getId())
                .orElseThrow(() -> new NoSuchElementException("Incident not found"));
        var events = incidentEventRepository.findAllByIncident_IdOrderByCreatedAtAsc(incidentId).stream()
                .map(event -> new IncidentEventResponse(event.getId(), event.getEventType(),
                        event.getDescription(), event.getCreatedAt())).toList();
        return toResponse(incident, events);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(String email) {
        User user = findUser(email);
        return new UserProfileResponse(user.getId(), user.getFirstName(), user.getLastName(),
                user.getEmail(), user.getTeam().getName());
    }

    @Transactional
    public void acknowledge(String email, java.util.UUID incidentId) {
        incidentService.acknowledgeForUser(incidentId, email);
    }

    @Transactional
    public void reject(String email, java.util.UUID incidentId, RejectIncidentRequest request) {
        if (request == null || request.getReason() == null || request.getReason().isBlank()) {
            throw new ConflictException("A rejection reason is required");
        }
        incidentService.rejectForUser(incidentId, email, request.getReason());
    }

    @Transactional
    public void resolve(String email, java.util.UUID incidentId) {
        incidentService.resolveForUser(incidentId, email);
    }

    private User findUser(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
    }

    private List<UserIncidentResponse> toResponses(List<Incident> incidents) {
        if (incidents.isEmpty()) return List.of();
        var ids = incidents.stream().map(Incident::getId).toList();
        var eventsByIncident = incidentEventRepository.findAllByIncident_IdInOrderByCreatedAtAsc(ids).stream()
                .collect(java.util.stream.Collectors.groupingBy(event -> event.getIncident().getId()));
        return incidents.stream().map(incident -> toResponse(incident,
                eventsByIncident.getOrDefault(incident.getId(), List.of()).stream()
                        .map(event -> new IncidentEventResponse(event.getId(), event.getEventType(),
                                event.getDescription(), event.getCreatedAt())).toList())).toList();
    }

    private UserIncidentResponse toResponse(Incident incident, List<IncidentEventResponse> events) {
        var assignedUser = incident.getAssignedUser();
        return new UserIncidentResponse(
                incident.getId(), incident.getDescription(), incident.getErrorCode(), incident.getStatus(),
                incident.getCreatedAt(), incident.getResolvedAt(), incident.getNextEscalationAt(),
                incident.getNextEscalationAt() == null ? 0 : Math.max(0,
                        Duration.between(LocalDateTime.now(), incident.getNextEscalationAt()).getSeconds()),
                incident.getCurrentEscalationLevel(), incident.getService().getName(),
                incident.getService().getTeam().getName(),
                assignedUser == null ? null : assignedUser.getFirstName() + " " + assignedUser.getLastName(),
                events);
    }
}
