package com.example.demo.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.ui.Model;

@Controller
public class AdminPagesController {
    @GetMapping({"/admin", "/admin/overview"}) public String overview() { return "admin/overview"; }
    @GetMapping("/admin/incidents") public String incidents() { return "admin/incidents"; }
    @GetMapping("/admin/incidents/{id}") public String incidentDetails(@PathVariable String id, Model model) { model.addAttribute("incidentId", id); return "admin/incident-details"; }
    @GetMapping("/admin/analytics") public String analytics() { return "admin/analytics"; }
    @GetMapping("/admin/services-health") public String services() { return "admin/services-health"; }
    @GetMapping("/admin/team-performance") public String teamPerformance() { return "admin/team-performance"; }
    @GetMapping("/admin/audit") public String audit() { return "admin/audit"; }
    @GetMapping("/admin/services") public String serviceManagement() { return "admin/services"; }
    @GetMapping("/admin/services/{id}") public String serviceDetails(@PathVariable String id, Model model) { model.addAttribute("serviceId", id); return "admin/service-details"; }
    @GetMapping("/admin/teams-users") public String teamsUsers() { return "admin/teams-users"; }
}
