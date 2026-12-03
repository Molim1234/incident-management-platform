package com.example.demo.service;

import com.example.demo.dto.AssignIncident;
import com.example.demo.dto.IncidentResponse;
import com.example.demo.entity.IncidentEvent;
import com.example.demo.entity.IncidentEventType;
import com.example.demo.entity.IncidentStatus;
import com.example.demo.exception.ConflictException;
import com.example.demo.mapper.IncidentMapper;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.entity.User;
import org.springframework.security.access.AccessDeniedException;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
@Transactional
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final IncidentMapper incidentMapper;
    private final IncidentEventRepository incidentEventRepository;
    private final UserRepository userRepository;
    private final EscalationService escalationService;

    public IncidentService(IncidentRepository incidentRepository, IncidentMapper incidentMapper,
                           IncidentEventRepository incidentEventRepository, UserRepository userRepository,
                           EscalationService escalationService) {
        this.incidentRepository = incidentRepository;
        this.incidentMapper = incidentMapper;
        this.incidentEventRepository = incidentEventRepository;
        this.userRepository = userRepository;
        this.escalationService = escalationService;
    }

    public List<IncidentResponse> getAllIncidents() {
        var list = incidentRepository.findAll();
        return incidentMapper.toIncidentResponseList(list);
    }

    public IncidentResponse getIncident(UUID uuid) {
        var incident = incidentRepository.findById(uuid)
                .orElseThrow(() -> new NoSuchElementException("Incident not found"));
        return incidentMapper.toIncidentResponse(incident);
    }

    public IncidentResponse setAcknowledge(UUID uuid, String actorEmail) {
        var incident = incidentRepository.findByIdForUpdate(uuid)
                .orElseThrow(() -> new NoSuchElementException("Incident not found"));
        User actor=userRepository.findByEmailIgnoreCase(actorEmail).orElse(null);
        return acknowledge(incident, "Incident acknowledged", actor);
    }

    public IncidentResponse acknowledgeForUser(UUID incidentId, String email) {
        User user = findUser(email);
        var incident = assignedIncidentForUpdate(incidentId, user);
        return acknowledge(incident, "Incident acknowledged by " + user.getFirstName() + " " + user.getLastName(), user);
    }

    private IncidentResponse acknowledge(com.example.demo.entity.Incident incident, String eventDescription) {
        return acknowledge(incident,eventDescription,null);
    }

    private IncidentResponse acknowledge(com.example.demo.entity.Incident incident, String eventDescription, User actor) {

        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            throw new ConflictException("Resolved incident cannot be acknowledged");
        }

        if (incident.getStatus() == IncidentStatus.ACKNOWLEDGED) {
            return incidentMapper.toIncidentResponse(incident);
        }

        incident.setStatus(IncidentStatus.ACKNOWLEDGED);
        incident.setNextEscalationAt(null);

        IncidentEvent event = new IncidentEvent(
                incident,
                IncidentEventType.ACKNOWLEDGED,
                eventDescription
        );
        if (actor != null) event.setActorUserId(actor.getId());

        incident.addEvent(event);
        incidentEventRepository.save(event);

        var savedIncident = incidentRepository.save(incident);
        return incidentMapper.toIncidentResponse(savedIncident);
    }

    public IncidentResponse setResolved(UUID uuid, String actorEmail) {
        var incident = incidentRepository.findByIdForUpdate(uuid)
                .orElseThrow(() -> new NoSuchElementException("Incident not found"));
        User actor=userRepository.findByEmailIgnoreCase(actorEmail).orElse(null);
        return resolve(incident, "Incident resolved", actor);
    }

    public IncidentResponse resolveForUser(UUID incidentId, String email) {
        User user = findUser(email);
        var incident = assignedIncidentForUpdate(incidentId, user);
        return resolve(incident, "Incident resolved by " + user.getFirstName() + " " + user.getLastName(), user);
    }

    private IncidentResponse resolve(com.example.demo.entity.Incident incident, String eventDescription) {
        return resolve(incident,eventDescription,null);
    }

    private IncidentResponse resolve(com.example.demo.entity.Incident incident, String eventDescription, User actor) {

        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            return incidentMapper.toIncidentResponse(incident);
        }

        incident.setStatus(IncidentStatus.RESOLVED);
        incident.setResolvedAt(LocalDateTime.now());
        incident.setNextEscalationAt(null);

        IncidentEvent event = new IncidentEvent(
                incident,
                IncidentEventType.RESOLVED,
                eventDescription
        );
        if (actor != null) event.setActorUserId(actor.getId());

        incident.addEvent(event);
        incidentEventRepository.save(event);

        var savedIncident = incidentRepository.save(incident);
        return incidentMapper.toIncidentResponse(savedIncident);
    }

    public IncidentResponse rejectForUser(UUID incidentId, String email, String reason) {
        User user = findUser(email);
        var incident = assignedIncidentForUpdate(incidentId, user);
        if (incident.getStatus() != IncidentStatus.OPEN) {
            throw new ConflictException("Only open incidents can be rejected");
        }
        escalationService.rejectIncident(incident, user, reason.trim(), LocalDateTime.now());
        return incidentMapper.toIncidentResponse(incidentRepository.save(incident));
    }

    private User findUser(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
    }

    private com.example.demo.entity.Incident assignedIncidentForUpdate(UUID incidentId, User user) {
        var incident = incidentRepository.findByIdForUpdate(incidentId)
                .orElseThrow(() -> new NoSuchElementException("Incident not found"));
        boolean sameAssignee = incident.getAssignedUser() != null
                && incident.getAssignedUser().getId().equals(user.getId());
        boolean sameTeam = incident.getService().getTeam().getId().equals(user.getTeam().getId());
        if (!sameAssignee || !sameTeam) {
            throw new AccessDeniedException("You are not authorized to manage this incident");
        }
        return incident;
    }

    public IncidentResponse assignIncident(@Valid AssignIncident assignIncident, UUID uuid, String actorEmail) {
        
        var incident = incidentRepository.findByIdForUpdate(uuid).orElseThrow(()-> new NoSuchElementException("Incident not found"));
        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            throw new ConflictException("Resolved incidents cannot be reassigned");
        }
        var user = userRepository.findById(assignIncident.getUserId()).orElseThrow(()-> new NoSuchElementException("User not found"));
        if(!user.getTeam().getId().equals(incident.getService().getTeam().getId())){

            throw new ConflictException("Team conflict");
        }

        User previous = incident.getAssignedUser();
        if (previous != null && previous.getId().equals(user.getId())) {
            throw new ConflictException("Incident is already assigned to this user");
        }
        incident.setAssignedUser(user);
        if (incident.getStatus() == IncidentStatus.OPEN) {
            var policy = incident.getService().getTeam().getEscalationPolicy();
            if (policy != null) {
                var level = policy.getLevels().stream().filter(candidate -> candidate.getUser().getId().equals(user.getId()))
                        .max(java.util.Comparator.comparingInt(com.example.demo.entity.EscalationLevel::getLevel)).orElse(null);
                if (level != null) {
                    incident.setCurrentEscalationLevel(level.getLevel());
                    boolean further = policy.getLevels().stream().anyMatch(candidate -> candidate.getLevel() > level.getLevel()
                            && !candidate.getUser().getId().equals(user.getId()));
                    incident.setNextEscalationAt(further ? LocalDateTime.now().plusMinutes(level.getTimeoutMinutes()) : null);
                }
            }
        }

        var savedIncident = incidentRepository.save(incident);
        var incidentEvent = new IncidentEvent(
                savedIncident,
                IncidentEventType.ASSIGNED,
                "Incident reassigned from " + (previous == null ? "Unassigned" : previous.getFirstName()+" "+previous.getLastName()+" ("+previous.getId()+")")
                        + " to " + user.getFirstName() + " " + user.getLastName() + " (" + user.getId() + ")"
        );
        incidentEvent.setPreviousAssigneeId(previous==null?null:previous.getId());
        incidentEvent.setNewAssigneeId(user.getId());
        incidentEvent.setActorUserId(userRepository.findByEmailIgnoreCase(actorEmail).map(User::getId).orElse(null));

        savedIncident.addEvent(incidentEvent);
        incidentEventRepository.save(incidentEvent);
        return incidentMapper.toIncidentResponse(savedIncident);
    }

    public List<IncidentResponse> getIncidentsByUser(UUID userId) {
        var user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        var listOfIncidentsByUser = incidentRepository.findAllByAssignedUser_IdAndService_Team_IdOrderByCreatedAtDesc(
                userId, user.getTeam().getId());
        return incidentMapper.toIncidentResponseList(listOfIncidentsByUser);
    }

    public List<IncidentResponse> getActiveIncidentsByUser(UUID userId) {
        var user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        var statuses = List.of(IncidentStatus.OPEN, IncidentStatus.ACKNOWLEDGED);
        var listOfActiveIncidentsByUser = incidentRepository.findActiveIncidentsByUserAndTeam(
                userId, user.getTeam().getId(), statuses);
        return incidentMapper.toIncidentResponseList(listOfActiveIncidentsByUser);
    }
}
