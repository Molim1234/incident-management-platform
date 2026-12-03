package com.example.demo.controller;

import com.example.demo.dto.CreateTeam;
import com.example.demo.dto.UpdateTeam;
import com.example.demo.dto.TeamResponse;
import com.example.demo.service.TeamService;
import com.example.demo.service.AuditLogService;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/teams")
public class TeamController {

    private final TeamService teamService;
    private final AuditLogService auditLogService;

    public TeamController(TeamService teamService, AuditLogService auditLogService) {
        this.teamService = teamService;
        this.auditLogService = auditLogService;
    }

    @PostMapping
    public TeamResponse createTeam(@RequestBody @Valid CreateTeam createTeam, Authentication actor){
        TeamResponse created=teamService.createTeam(createTeam);
        auditLogService.record(actor,"TEAM_CREATED","TEAM",created.getId().toString(),"Team created: "+created.getName(),null);
        return created;
    }

    @GetMapping
    public List<TeamResponse> getAllTeams(){
        return teamService.getAllTeams();
    }

    @PutMapping("/{uuid}")
    public TeamResponse updateTeam(@PathVariable UUID uuid,@RequestBody @Valid UpdateTeam request,Authentication actor) {
        TeamResponse updated=teamService.updateTeam(uuid,request.name());
        auditLogService.record(actor,"TEAM_UPDATED","TEAM",uuid.toString(),"Team updated: "+updated.getName(),null);
        return updated;
    }

    @GetMapping("/{uuid}")
    public TeamResponse getTeam(@PathVariable UUID uuid){
        return teamService.getTeam(uuid);
    }

    @DeleteMapping("/{uuid}")
    public void deleteTeam(@PathVariable UUID uuid, Authentication actor){
        teamService.deleteTeam(uuid);
        auditLogService.record(actor,"TEAM_DELETED","TEAM",uuid.toString(),"Team deleted",null);
    }

}
