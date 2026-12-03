package com.example.demo.controller;


import com.example.demo.dto.AddEscalationLevelRequest;
import com.example.demo.dto.EscalationLevelResponse;
import com.example.demo.service.EscalationPolicyService;
import com.example.demo.service.AuditLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/escalation-policies")
public class EscalationPolicyController {

    private final EscalationPolicyService escalationPolicyService;
    private final AuditLogService auditLogService;

    @PostMapping("/{teamId}/levels")
    public void addEscalationLevel(@PathVariable UUID teamId,
                                   @RequestBody @Valid AddEscalationLevelRequest addEscalationLevelRequest
                                   , Authentication actor
                                   ){
        escalationPolicyService.addEscalationLevel(teamId, addEscalationLevelRequest);
        auditLogService.record(actor,"ESCALATION_POLICY_CHANGED","TEAM",teamId.toString(),"Escalation policy level added",null);
    }

    @GetMapping("/{teamId}/levels")
    public List<EscalationLevelResponse> getAllLevelsByTeam(@PathVariable UUID teamId){
        return escalationPolicyService.getAllLevelsByteam(teamId);
    }



}
