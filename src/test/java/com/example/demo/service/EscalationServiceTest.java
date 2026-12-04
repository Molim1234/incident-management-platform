package com.example.demo.service;

import com.example.demo.entity.*;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EscalationServiceTest {

    @Test
    void overdueOpenIncidentMovesToNextEligibleLevelAndSchedulesNextDeadline() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        IncidentEventRepository events = mock(IncidentEventRepository.class);
        EscalationService service = new EscalationService(incidents, events);
        Incident incident = incidentWithPolicy(true);
        when(incidents.findOverdueIncidentsForEscalationForUpdate(eq(IncidentStatus.OPEN), any()))
                .thenReturn(List.of(incident));

        service.checkIncidentsForEscalation();

        assertEquals(IncidentStatus.OPEN, incident.getStatus());
        assertEquals(2, incident.getCurrentEscalationLevel());
        assertEquals("next@example.test", incident.getAssignedUser().getEmail());
        assertNotNull(incident.getNextEscalationAt());
        assertTrue(incident.getNextEscalationAt().isAfter(LocalDateTime.now()));
        verify(incidents).saveAndFlush(incident);
        verify(events).saveAndFlush(argThat(event -> event.getEventType() == IncidentEventType.ESCALATED));
    }

    @Test
    void exhaustedRejectedIncidentIsAuditedAndUnassignedRatherThanDiscarded() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        IncidentEventRepository events = mock(IncidentEventRepository.class);
        EscalationService service = new EscalationService(incidents, events);
        Incident incident = incidentWithPolicy(false);
        User assignee = incident.getAssignedUser();

        service.rejectIncident(incident, assignee, "Cannot access this service", LocalDateTime.now());

        assertEquals(IncidentStatus.OPEN, incident.getStatus());
        assertNull(incident.getAssignedUser());
        assertNull(incident.getNextEscalationAt());
        verify(events).save(argThat(event -> event.getEventType() == IncidentEventType.REJECTED
                && event.getDescription().contains("Cannot access this service")));
        verify(events).saveAndFlush(argThat(event -> event.getEventType() == IncidentEventType.ESCALATION_EXHAUSTED));
        verify(incidents).saveAndFlush(incident);
    }

    @Test
    void escalationSelectionUsesPessimisticWriteLockToPreventConcurrentDuplicateRuns() throws Exception {
        Lock lock = IncidentRepository.class
                .getMethod("findOverdueIncidentsForEscalationForUpdate", IncidentStatus.class, LocalDateTime.class)
                .getAnnotation(Lock.class);

        assertNotNull(lock);
        assertEquals(LockModeType.PESSIMISTIC_WRITE, lock.value());
    }

    @Test
    void overdueQueryRequiresOpenStatusAndDeadlineAtOrBeforeCurrentTime() throws Exception {
        Query query = IncidentRepository.class
                .getMethod("findOverdueIncidentsForEscalationForUpdate", IncidentStatus.class, LocalDateTime.class)
                .getAnnotation(Query.class);

        assertNotNull(query);
        assertTrue(query.value().contains("i.status = :status"));
        assertTrue(query.value().contains("i.nextEscalationAt is not null"));
        assertTrue(query.value().contains("i.nextEscalationAt <= :now"));
    }

    @Test
    void overdueSingleLevelIncidentIsExhaustedWithoutInventingAnotherAssignee() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        IncidentEventRepository events = mock(IncidentEventRepository.class);
        EscalationService service = new EscalationService(incidents, events);
        Incident incident = incidentWithPolicy(false);
        when(incidents.findOverdueIncidentsForEscalationForUpdate(eq(IncidentStatus.OPEN), any()))
                .thenReturn(List.of(incident));

        service.checkIncidentsForEscalation();

        assertNull(incident.getAssignedUser());
        assertNull(incident.getNextEscalationAt());
        assertEquals(1, incident.getCurrentEscalationLevel());
        verify(incidents).saveAndFlush(incident);
        verify(events).saveAndFlush(argThat(event -> event.getEventType() == IncidentEventType.ESCALATION_EXHAUSTED));
    }

    @Test
    void overdueLevelTwoIncidentMovesToLevelThreeRatherThanRepeatingLevelTwo() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        IncidentEventRepository events = mock(IncidentEventRepository.class);
        EscalationService service = new EscalationService(incidents, events);
        Incident incident = incidentWithPolicy(true);
        incident.setCurrentEscalationLevel(2);
        incident.setAssignedUser(incident.getService().getTeam().getEscalationPolicy().getLevels().get(1).getUser());
        when(incidents.findOverdueIncidentsForEscalationForUpdate(eq(IncidentStatus.OPEN), any()))
                .thenReturn(List.of(incident));

        service.checkIncidentsForEscalation();

        assertEquals(3, incident.getCurrentEscalationLevel());
        assertEquals("following@example.test", incident.getAssignedUser().getEmail());
        assertNull(incident.getNextEscalationAt());
        verify(incidents).saveAndFlush(incident);
    }

    @Test
    void duplicateManualEscalationInShortWindowIsRejected() {
        IncidentRepository incidents=mock(IncidentRepository.class);
        IncidentEventRepository events=mock(IncidentEventRepository.class);
        Incident incident=incidentWithPolicy(true);
        IncidentEvent previous=new IncidentEvent(incident,IncidentEventType.ESCALATED,"Manually escalated by admin@example.test; reassigned");
        previous.setCreatedAt(LocalDateTime.now().minusSeconds(2));
        when(events.findFirstByIncident_IdAndEventTypeOrderByCreatedAtDesc(incident.getId(),IncidentEventType.ESCALATED))
                .thenReturn(java.util.Optional.of(previous));

        assertThrows(com.example.demo.exception.ConflictException.class,
                ()->new EscalationService(incidents,events).escalateManually(incident,"admin@example.test",LocalDateTime.now()));
        verify(incidents,never()).save(any());
    }

    private static Incident incidentWithPolicy(boolean hasNextLevel) {
        Team team = new Team("Platform");
        team.setId(UUID.randomUUID());
        User current = user("current@example.test", team);
        User next = user("next@example.test", team);
        User following = user("following@example.test", team);
        EscalationPolicy policy = new EscalationPolicy("Platform escalation", team);
        policy.addLevel(new EscalationLevel(1, 4, current));
        if (hasNextLevel) {
            policy.addLevel(new EscalationLevel(2, 7, next));
            policy.addLevel(new EscalationLevel(3, 12, following));
        }
        team.setEscalationPolicy(policy);
        Services service = new Services();
        service.setTeam(team);
        Incident incident = new Incident();
        incident.setService(service);
        incident.setAssignedUser(current);
        incident.setStatus(IncidentStatus.OPEN);
        incident.setCurrentEscalationLevel(1);
        incident.setNextEscalationAt(LocalDateTime.now().minusMinutes(1));
        return incident;
    }

    private static User user(String email, Team team) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFirstName("Team");
        user.setLastName("Member");
        user.setEmail(email);
        user.setTeam(team);
        user.setRole(UserRole.USER);
        return user;
    }
}
