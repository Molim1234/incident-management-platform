package com.example.demo.security;

import com.example.demo.entity.Team;
import com.example.demo.entity.User;
import com.example.demo.entity.UserRole;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IncidentAccessTest {
    @Mock private IncidentRepository incidentRepository;
    @Mock private UserRepository userRepository;

    @Test
    void userMustOwnIncidentAndBelongToItsTeam() {
        IncidentAccess access = new IncidentAccess(incidentRepository, userRepository);
        UUID userId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        Team team = new Team("Core");
        team.setId(teamId);
        User user = new User();
        user.setId(userId);
        user.setTeam(team);
        user.setRole(UserRole.USER);
        when(userRepository.findByEmailIgnoreCase("user@example.test")).thenReturn(Optional.of(user));
        when(incidentRepository.existsByIdAndAssignedUser_IdAndService_Team_Id(incidentId, userId, teamId))
                .thenReturn(true);
        var authentication = new TestingAuthenticationToken("user@example.test", "ignored", "ROLE_USER");

        assertTrue(access.canAccessIncident(authentication, incidentId));
        verify(incidentRepository).existsByIdAndAssignedUser_IdAndService_Team_Id(incidentId, userId, teamId);
    }

    @Test
    void administratorCanAccessIncidentWithoutUserScopeLookup() {
        IncidentAccess access = new IncidentAccess(incidentRepository, userRepository);
        var authentication = new TestingAuthenticationToken("admin@example.test", "ignored", "ROLE_ADMIN");

        assertTrue(access.canAccessIncident(authentication, UUID.randomUUID()));
        verifyNoInteractions(incidentRepository, userRepository);
    }
}
