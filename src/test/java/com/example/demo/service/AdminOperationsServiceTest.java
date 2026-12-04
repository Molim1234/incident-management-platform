package com.example.demo.service;

import com.example.demo.entity.*;
import com.example.demo.dto.UserResponse;
import com.example.demo.exception.ConflictException;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminOperationsServiceTest {
    private AdminOperationsService service(IncidentRepository incidents,IncidentEventRepository events,UserRepository users) {
        return service(incidents,events,users,mock(UserService.class),mock(EscalationPolicyService.class));
    }

    private AdminOperationsService service(IncidentRepository incidents,IncidentEventRepository events,UserRepository users,
            UserService userService,EscalationPolicyService escalationPolicyService) {
        return new AdminOperationsService(incidents,events,mock(AlertRepository.class),mock(ServiceRepository.class),
                mock(TeamRepository.class),users,mock(NamedParameterJdbcTemplate.class),mock(EscalationService.class),
                mock(AuditLogService.class),mock(ServiceMonitoringService.class),userService,escalationPolicyService,
                mock(TeamService.class),mock(ServiceService.class));
    }

    @Test
    void userCreationAddsRequestedLevelAndReturnsItsAssignedNumber() {
        UserService userService=mock(UserService.class);
        EscalationPolicyService policies=mock(EscalationPolicyService.class);
        UserResponse created=new UserResponse(UUID.randomUUID(),"David","Smith","david@example.test",
                UUID.randomUUID(),"Platform",UserRole.USER);
        var request=new com.example.demo.dto.CreateUser("David","Smith","david@example.test","long-secure-password",created.getTeamId());
        request.setEscalationTimeoutMinutes(30);
        when(userService.createUser(request)).thenReturn(created);
        when(policies.addEscalationLevel(eq(created.getTeamId()),any())).thenReturn(3);

        var result=(UserResponse)service(mock(IncidentRepository.class),mock(IncidentEventRepository.class),
                mock(UserRepository.class),userService,policies).createUser(request,
                new TestingAuthenticationToken("admin@example.test","","ROLE_ADMIN"));

        assertEquals(3,result.getEscalationLevel());
        verify(policies).addEscalationLevel(eq(created.getTeamId()),argThat(levelRequest ->
                levelRequest.getUserId().equals(created.getId()) && levelRequest.getTimeoutMinutes()==30));
    }

    @Test
    void userCreationWithoutTimeoutDoesNotCreateAnEscalationLevel() {
        UserService userService=mock(UserService.class);
        EscalationPolicyService policies=mock(EscalationPolicyService.class);
        UserResponse created=new UserResponse(UUID.randomUUID(),"Sam","Lee","sam@example.test",
                UUID.randomUUID(),"Platform",UserRole.USER);
        var request=new com.example.demo.dto.CreateUser("Sam","Lee","sam@example.test","long-secure-password",created.getTeamId());
        when(userService.createUser(request)).thenReturn(created);

        var result=(UserResponse)service(mock(IncidentRepository.class),mock(IncidentEventRepository.class),
                mock(UserRepository.class),userService,policies).createUser(request,
                new TestingAuthenticationToken("admin@example.test","","ROLE_ADMIN"));

        assertNull(result.getEscalationLevel());
        verifyNoInteractions(policies);
    }

    @Test
    void escalationFailurePropagatesSoTransactionalUserCreationCanRollBack() throws NoSuchMethodException {
        UserService userService=mock(UserService.class);
        EscalationPolicyService policies=mock(EscalationPolicyService.class);
        UserResponse created=new UserResponse(UUID.randomUUID(),"David","Smith","david@example.test",
                UUID.randomUUID(),"Platform",UserRole.USER);
        var request=new com.example.demo.dto.CreateUser("David","Smith","david@example.test","long-secure-password",created.getTeamId());
        request.setEscalationTimeoutMinutes(30);
        when(userService.createUser(request)).thenReturn(created);
        when(policies.addEscalationLevel(eq(created.getTeamId()),any()))
                .thenThrow(new IllegalStateException("policy save failed"));
        var adminService=service(mock(IncidentRepository.class),mock(IncidentEventRepository.class),
                mock(UserRepository.class),userService,policies);

        assertThrows(IllegalStateException.class,()->adminService.createUser(request,
                new TestingAuthenticationToken("admin@example.test","","ROLE_ADMIN")));
        assertNotNull(AdminOperationsService.class.getMethod("createUser",
                com.example.demo.dto.CreateUser.class,org.springframework.security.core.Authentication.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class));
    }

    @Test
    void incidentSearchWithoutFiltersUsesUnrestrictedSpecification() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        when(incidents.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(java.util.List.of()));

        var result = service(incidents, mock(IncidentEventRepository.class), mock(UserRepository.class))
                .searchIncidents(null, null, null, null, null, null, null, null,
                        null, null, 0, 20, "createdAt", "desc");

        assertTrue(result.isEmpty());
        verify(incidents).findAll(any(Specification.class), any(PageRequest.class));
    }

    @Test
    void crossTeamReassignmentIsRejectedWithoutChangingIncident() {
        IncidentRepository incidents=mock(IncidentRepository.class); IncidentEventRepository events=mock(IncidentEventRepository.class);
        UserRepository users=mock(UserRepository.class); UUID id=UUID.randomUUID(), userId=UUID.randomUUID();
        Team currentTeam=new Team("Current"),otherTeam=new Team("Other"); currentTeam.setId(UUID.randomUUID());otherTeam.setId(UUID.randomUUID());
        Services serviceEntity=new Services();serviceEntity.setTeam(currentTeam);
        Incident incident=new Incident();incident.setService(serviceEntity);incident.setStatus(IncidentStatus.OPEN);
        User target=new User();target.setId(userId);target.setTeam(otherTeam);
        when(incidents.findByIdForUpdate(id)).thenReturn(Optional.of(incident));when(users.findById(userId)).thenReturn(Optional.of(target));

        assertThrows(ConflictException.class,()->service(incidents,events,users).reassign(id,userId,
                new TestingAuthenticationToken("admin@example.test","", "ROLE_ADMIN")));
        verify(incidents,never()).save(any());verifyNoInteractions(events);
    }

    @Test
    void resolvedIncidentCannotBeReassigned() {
        IncidentRepository incidents=mock(IncidentRepository.class);Incident incident=new Incident();incident.setStatus(IncidentStatus.RESOLVED);
        UUID id=UUID.randomUUID();when(incidents.findByIdForUpdate(id)).thenReturn(Optional.of(incident));
        assertThrows(ConflictException.class,()->service(incidents,mock(IncidentEventRepository.class),mock(UserRepository.class))
                .reassign(id,UUID.randomUUID(),new TestingAuthenticationToken("admin@example.test","","ROLE_ADMIN")));
        verify(incidents,never()).save(any());
    }

    @Test
    void reassignRecordsPreviousAndNewUserWithoutChangingStatus() {
        IncidentRepository incidents=mock(IncidentRepository.class); IncidentEventRepository events=mock(IncidentEventRepository.class);
        UserRepository users=mock(UserRepository.class); UUID id=UUID.randomUUID(), nextId=UUID.randomUUID();
        Team team=new Team("Core");team.setId(UUID.randomUUID());Services serviceEntity=new Services();serviceEntity.setName("API");serviceEntity.setTeam(team);
        User previous=new User();previous.setId(UUID.randomUUID());previous.setFirstName("Old");previous.setLastName("Owner");previous.setTeam(team);
        User next=new User();next.setId(nextId);next.setFirstName("New");next.setLastName("Owner");next.setTeam(team);
        Incident incident=new Incident();incident.setService(serviceEntity);incident.setAssignedUser(previous);incident.setStatus(IncidentStatus.OPEN);
        when(incidents.findByIdForUpdate(id)).thenReturn(Optional.of(incident));when(users.findById(nextId)).thenReturn(Optional.of(next));
        when(incidents.save(incident)).thenReturn(incident);
        var admin=new TestingAuthenticationToken("admin@example.test","", "ROLE_ADMIN");

        service(incidents,events,users).reassign(id,nextId,admin);

        assertSame(next,incident.getAssignedUser());assertEquals(IncidentStatus.OPEN,incident.getStatus());
        verify(events).save(argThat(event -> event.getEventType()==IncidentEventType.ASSIGNED
                && previous.getId().equals(event.getPreviousAssigneeId())
                && nextId.equals(event.getNewAssigneeId())
                && event.getDescription().contains(previous.getId().toString())
                && event.getDescription().contains(nextId.toString())));
    }
}
