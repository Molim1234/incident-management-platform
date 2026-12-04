package com.example.demo.service;

import com.example.demo.dto.AddEscalationLevelRequest;
import com.example.demo.entity.EscalationLevel;
import com.example.demo.entity.EscalationPolicy;
import com.example.demo.entity.IncidentStatus;
import com.example.demo.entity.Team;
import com.example.demo.entity.User;
import com.example.demo.mapper.EscalationLevelMapper;
import com.example.demo.repository.EscalationPolicyRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.TeamRepository;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EscalationPolicyServiceTest {
    @Test
    void rejectsUserWhoDoesNotBelongToSelectedTeam() {
        EscalationPolicyRepository policies = mock(EscalationPolicyRepository.class);
        UserRepository users = mock(UserRepository.class);
        TeamRepository teams = mock(TeamRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        EscalationPolicyService service = new EscalationPolicyService(
                policies, users, teams, new EscalationLevelMapper(), incidents);

        Team selectedTeam = new Team("Frontend");
        selectedTeam.setId(UUID.randomUUID());
        Team anotherTeam = new Team("Backend");
        anotherTeam.setId(UUID.randomUUID());
        EscalationPolicy policy = new EscalationPolicy("Frontend policy", selectedTeam);
        User wrongTeamUser = new User();
        wrongTeamUser.setId(UUID.randomUUID());
        wrongTeamUser.setTeam(anotherTeam);
        AddEscalationLevelRequest request = new AddEscalationLevelRequest();
        request.setUserId(wrongTeamUser.getId());
        request.setTimeoutMinutes(15);

        when(policies.findByTeam_IdForUpdate(selectedTeam.getId())).thenReturn(Optional.of(policy));
        when(users.findById(wrongTeamUser.getId())).thenReturn(Optional.of(wrongTeamUser));

        assertThrows(IllegalArgumentException.class,
                () -> service.addEscalationLevel(selectedTeam.getId(), request));
        verify(policies, never()).save(any());
        verifyNoInteractions(incidents);
    }

    @Test
    void assignsSequentialLevelsPerTeamAndKeepsDifferentTeamsIndependent() {
        EscalationPolicyRepository policies=mock(EscalationPolicyRepository.class);
        UserRepository users=mock(UserRepository.class);
        IncidentRepository incidents=mock(IncidentRepository.class);
        TeamRepository teams=mock(TeamRepository.class);
        EscalationPolicyService service=new EscalationPolicyService(
                policies,users,teams,new EscalationLevelMapper(),incidents);

        Team platform=new Team("Platform");platform.setId(UUID.randomUUID());
        Team payments=new Team("Payments");payments.setId(UUID.randomUUID());
        EscalationPolicy platformPolicy=new EscalationPolicy("Platform policy",platform);
        EscalationPolicy paymentsPolicy=new EscalationPolicy("Payments policy",payments);
        when(policies.findByTeam_IdForUpdate(platform.getId())).thenReturn(Optional.of(platformPolicy));
        when(policies.findByTeam_IdForUpdate(payments.getId())).thenReturn(Optional.of(paymentsPolicy));
        when(incidents.findByService_Team_IdAndStatusAndNextEscalationAtIsNull(any(),eq(IncidentStatus.OPEN)))
                .thenReturn(java.util.List.of());

        User ada=user(platform,"ada@example.test");
        User ben=user(platform,"ben@example.test");
        User cy=user(platform,"cy@example.test");
        User dee=user(payments,"dee@example.test");
        when(users.findById(any())).thenAnswer(invocation -> java.util.stream.Stream.of(ada,ben,cy,dee)
                .filter(candidate -> candidate.getId().equals(invocation.getArgument(0)))
                .findFirst());

        assertEquals(1,service.addEscalationLevel(platform.getId(),request(ada,15)));
        assertEquals(2,service.addEscalationLevel(platform.getId(),request(ben,20)));
        assertEquals(3,service.addEscalationLevel(platform.getId(),request(cy,30)));
        assertEquals(1,service.addEscalationLevel(payments.getId(),request(dee,10)));
        assertEquals(java.util.List.of(1,2,3),platformPolicy.getLevels().stream().map(EscalationLevel::getLevel).toList());
        assertEquals(15,platformPolicy.getLevels().get(0).getTimeoutMinutes());
        assertEquals(20,platformPolicy.getLevels().get(1).getTimeoutMinutes());
        assertEquals(30,platformPolicy.getLevels().get(2).getTimeoutMinutes());
        assertEquals(1,paymentsPolicy.getLevels().get(0).getLevel());
    }

    @Test
    void serializesConcurrentLevelAssignmentsByLockingTheTeamPolicy() throws Exception {
        Lock lock=EscalationPolicyRepository.class.getMethod("findByTeam_IdForUpdate",UUID.class)
                .getAnnotation(Lock.class);
        assertNotNull(lock);
        assertEquals(LockModeType.PESSIMISTIC_WRITE,lock.value());
    }

    private static AddEscalationLevelRequest request(User user,int timeout) {
        AddEscalationLevelRequest request=new AddEscalationLevelRequest();
        request.setUserId(user.getId());
        request.setTimeoutMinutes(timeout);
        return request;
    }

    private static User user(Team team,String email) {
        User user=new User();
        user.setId(UUID.randomUUID());
        user.setTeam(team);
        user.setEmail(email);
        return user;
    }
}
