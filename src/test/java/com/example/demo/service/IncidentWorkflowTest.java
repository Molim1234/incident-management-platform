package com.example.demo.service;

import com.example.demo.entity.*;
import com.example.demo.mapper.IncidentMapper;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IncidentWorkflowTest {
    @Mock private IncidentRepository incidentRepository;
    @Mock private IncidentEventRepository incidentEventRepository;
    @Mock private UserRepository userRepository;
    @Mock private EscalationService escalationService;

    private IncidentService incidentService;
    private UUID incidentId;
    private User assignee;
    private Incident incident;

    @BeforeEach
    void setUp() {
        incidentService = new IncidentService(incidentRepository, new IncidentMapper(), incidentEventRepository,
                userRepository, escalationService);
        incidentId = UUID.randomUUID();
        Team team = new Team("Platform");
        team.setId(UUID.randomUUID());
        assignee = user(UUID.randomUUID(), "Ada", "Lovelace", team);
        Services service = new Services();
        service.setTeam(team);
        incident = new Incident();
        incident.setService(service);
        incident.setAssignedUser(assignee);
        incident.setStatus(IncidentStatus.OPEN);
        incident.setNextEscalationAt(LocalDateTime.now().plusMinutes(5));
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        lenient().when(incidentRepository.save(any(Incident.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findByEmailIgnoreCase("ada@example.test")).thenReturn(Optional.of(assignee));
    }

    @Test
    void acknowledgingAssignedIncidentStopsDeadlineAndRecordsEvent() {
        incidentService.acknowledgeForUser(incidentId, "ada@example.test");

        assertEquals(IncidentStatus.ACKNOWLEDGED, incident.getStatus());
        assertNull(incident.getNextEscalationAt());
        ArgumentCaptor<IncidentEvent> event = ArgumentCaptor.forClass(IncidentEvent.class);
        verify(incidentEventRepository).save(event.capture());
        assertEquals(IncidentEventType.ACKNOWLEDGED, event.getValue().getEventType());
    }

    @Test
    void anotherUsersIncidentCannotBeChangedByGuessingItsId() {
        incident.setAssignedUser(user(UUID.randomUUID(), "Grace", "Hopper", incident.getService().getTeam()));

        assertThrows(AccessDeniedException.class,
                () -> incidentService.acknowledgeForUser(incidentId, "ada@example.test"));

        verify(incidentRepository, never()).save(any());
        verifyNoInteractions(incidentEventRepository);
    }

    @Test
    void resolvingIncidentSetsTimestampAndAddsResolvedEvent() {
        incidentService.resolveForUser(incidentId, "ada@example.test");

        assertEquals(IncidentStatus.RESOLVED, incident.getStatus());
        assertNotNull(incident.getResolvedAt());
        assertNull(incident.getNextEscalationAt());
        ArgumentCaptor<IncidentEvent> event = ArgumentCaptor.forClass(IncidentEvent.class);
        verify(incidentEventRepository).save(event.capture());
        assertEquals(IncidentEventType.RESOLVED, event.getValue().getEventType());
    }

    @Test
    void rejectionDelegatesToEscalationAndLeavesIncidentOpen() {
        incidentService.rejectForUser(incidentId, "ada@example.test", "Outside my service area");

        assertEquals(IncidentStatus.OPEN, incident.getStatus());
        verify(escalationService).rejectIncident(eq(incident), eq(assignee),
                eq("Outside my service area"), any(LocalDateTime.class));
    }

    private static User user(UUID id, String first, String last, Team team) {
        User user = new User();
        user.setId(id);
        user.setFirstName(first);
        user.setLastName(last);
        user.setEmail(first.toLowerCase() + "@example.test");
        user.setTeam(team);
        user.setRole(UserRole.USER);
        user.setPasswordHash("hash");
        return user;
    }
}
