package com.example.demo.service;

import com.example.demo.entity.Team;
import com.example.demo.entity.User;
import com.example.demo.entity.UserRole;
import com.example.demo.repository.IncidentEventRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserIncidentServiceTest {
    @Mock private UserRepository userRepository;
    @Mock private IncidentRepository incidentRepository;
    @Mock private IncidentEventRepository incidentEventRepository;
    @Mock private IncidentService incidentService;

    @Test
    void dashboardCountsOnlyIncidentsForAuthenticatedUsersTeamAndAssignment() {
        UUID userId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Team team = new Team("Operations");
        team.setId(teamId);
        User user = new User();
        user.setId(userId);
        user.setEmail("operator@example.test");
        user.setTeam(team);
        user.setRole(UserRole.USER);
        when(userRepository.findByEmailIgnoreCase("operator@example.test")).thenReturn(Optional.of(user));
        when(incidentRepository.countByAssignedUser_IdAndService_Team_Id(userId, teamId)).thenReturn(8L);
        when(incidentRepository.countByAssignedUser_IdAndService_Team_IdAndStatus(userId, teamId,
                com.example.demo.entity.IncidentStatus.OPEN)).thenReturn(3L);
        when(incidentRepository.countByAssignedUser_IdAndService_Team_IdAndStatus(userId, teamId,
                com.example.demo.entity.IncidentStatus.ACKNOWLEDGED)).thenReturn(2L);
        when(incidentRepository.countByAssignedUser_IdAndService_Team_IdAndStatus(userId, teamId,
                com.example.demo.entity.IncidentStatus.RESOLVED)).thenReturn(3L);

        var service = new UserIncidentService(userRepository, incidentRepository,
                incidentEventRepository, incidentService);
        var result = service.getDashboard("operator@example.test");

        assertEquals(8, result.myAssignedIncidents());
        assertEquals(3, result.incomingIncidents());
        assertEquals(2, result.myAcknowledgedIncidents());
        assertEquals(3, result.myResolvedIncidents());
        verify(incidentRepository).findTop5ByAssignedUser_IdAndService_Team_IdOrderByCreatedAtDesc(userId, teamId);
        verifyNoInteractions(incidentEventRepository);
    }
}
