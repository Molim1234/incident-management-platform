package com.example.demo.service;

import com.example.demo.dto.AddEscalationLevelRequest;
import com.example.demo.dto.EscalationLevelResponse;
import com.example.demo.entity.EscalationLevel;
import com.example.demo.entity.Incident;
import com.example.demo.entity.IncidentStatus;
import com.example.demo.mapper.EscalationLevelMapper;
import com.example.demo.repository.EscalationPolicyRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.TeamRepository;
import com.example.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EscalationPolicyService {

    private final EscalationPolicyRepository escalationPolicyRepository;
    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final EscalationLevelMapper escalationLevelMapper;
    private final IncidentRepository incidentRepository;


    @Transactional
    public Integer addEscalationLevel(UUID teamId, AddEscalationLevelRequest addEscalationLevelRequest) {

        var policy = escalationPolicyRepository.findByTeam_IdForUpdate(teamId)
                .orElseThrow(() -> new NoSuchElementException("Escalation policy not found"));

        var team = policy.getTeam();

        var user = userRepository.findById(addEscalationLevelRequest.getUserId())
                .orElseThrow(() -> new NoSuchElementException("User not found"));

        if (!user.getTeam().getId().equals(team.getId())) {
            throw new IllegalArgumentException("User does not belong to this team");
        }

        Integer nextLevel = policy.getLevels().stream()
                .map(EscalationLevel::getLevel)
                .max(Integer::compareTo)
                .orElse(0) + 1;

        EscalationLevel level = new EscalationLevel(
                nextLevel,
                addEscalationLevelRequest.getTimeoutMinutes(),
                user
        );

        policy.addLevel(level);
        escalationPolicyRepository.save(policy);

        var incidents = incidentRepository
                .findByService_Team_IdAndStatusAndNextEscalationAtIsNull(
                        teamId,
                        IncidentStatus.OPEN
                );

        for (Incident incident : incidents) {

            Integer currentLevel = incident.getCurrentEscalationLevel();
            if (currentLevel == null) {
                continue;
            }

            var currentEscalationLevel = policy.getLevels().stream()
                    .filter(l -> l.getLevel() == currentLevel)
                    .findFirst()
                    .orElse(null);

            if (currentEscalationLevel == null) {
                continue;
            }

            UUID currentAssigneeId = incident.getAssignedUser() == null
                    ? null : incident.getAssignedUser().getId();
            boolean hasNextLevel = policy.getLevels().stream()
                    .filter(l -> l.getLevel() > currentLevel)
                    .anyMatch(l -> currentAssigneeId == null
                            || !currentAssigneeId.equals(l.getUser().getId()));

            if (!hasNextLevel) {
                continue;
            }

            incident.setNextEscalationAt(
                    LocalDateTime.now().plusMinutes(
                            currentEscalationLevel.getTimeoutMinutes()
                    )
            );

            incidentRepository.save(incident);
        }
        return nextLevel;
    }

    @Transactional
    public List<EscalationLevelResponse> getAllLevelsByteam(UUID teamId) {
        var team = teamRepository.findById(teamId).orElseThrow(()-> new NoSuchElementException("Team not found"));
        var levels = team.getEscalationPolicy().getLevels()
                .stream()
                .sorted(Comparator.comparing(EscalationLevel::getLevel))
                .toList();
        return escalationLevelMapper.toEscalationLevelResponseList(levels);
    }
}
