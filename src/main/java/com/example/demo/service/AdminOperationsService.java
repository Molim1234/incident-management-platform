package com.example.demo.service;

import com.example.demo.dto.*;
import com.example.demo.entity.*;
import com.example.demo.exception.ConflictException;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AdminOperationsService {
    private final IncidentRepository incidents;
    private final IncidentEventRepository events;
    private final AlertRepository alerts;
    private final ServiceRepository services;
    private final TeamRepository teams;
    private final UserRepository users;
    private final NamedParameterJdbcTemplate jdbc;
    private final EscalationService escalationService;
    private final AuditLogService audit;
    private final ServiceMonitoringService monitoring;
    private final UserService userService;
    private final EscalationPolicyService escalationPolicyService;
    private final TeamService teamService;
    private final ServiceService serviceService;

    @Transactional(readOnly = true)
    public Page<AdminIncidentResponse> searchIncidents(String q, IncidentStatus status, UUID serviceId,
            UUID teamId, UUID userId, Integer level, LocalDateTime from, LocalDateTime to,
            Boolean assigned, Boolean overdue, int page, int size, String sort, String direction) {
        // Spring Data rejects a null Specification, which occurs when no filters are selected.
        Specification<Incident> spec = (root, query, criteriaBuilder) -> criteriaBuilder.conjunction();
        if (status != null) spec = spec.and((r,x,c) -> c.equal(r.get("status"), status));
        if (serviceId != null) spec = spec.and((r,x,c) -> c.equal(r.get("service").get("id"), serviceId));
        if (teamId != null) spec = spec.and((r,x,c) -> c.equal(r.get("service").get("team").get("id"), teamId));
        if (userId != null) spec = spec.and((r,x,c) -> c.equal(r.get("assignedUser").get("id"), userId));
        if (level != null) spec = spec.and((r,x,c) -> c.equal(r.get("currentEscalationLevel"), level));
        if (from != null) spec = spec.and((r,x,c) -> c.greaterThanOrEqualTo(r.get("createdAt"), from));
        if (to != null) spec = spec.and((r,x,c) -> c.lessThanOrEqualTo(r.get("createdAt"), to));
        if (assigned != null) spec = spec.and((r,x,c) -> assigned ? c.isNotNull(r.get("assignedUser")) : c.isNull(r.get("assignedUser")));
        if (overdue != null) spec = spec.and((r,x,c) -> overdue
                ? c.and(c.equal(r.get("status"), IncidentStatus.OPEN), c.isNotNull(r.get("nextEscalationAt")), c.lessThan(r.get("nextEscalationAt"), LocalDateTime.now()))
                : c.or(c.notEqual(r.get("status"), IncidentStatus.OPEN), c.isNull(r.get("nextEscalationAt")), c.greaterThanOrEqualTo(r.get("nextEscalationAt"), LocalDateTime.now())));
        if (q != null && !q.isBlank()) {
            String term = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((r,x,c) -> c.or(c.like(c.lower(r.get("id").as(String.class)), term),
                    c.like(c.lower(r.get("errorCode")), term), c.like(c.lower(r.get("description")), term),
                    c.like(c.lower(r.join("service").get("name")), term),
                    c.like(c.lower(r.join("assignedUser", jakarta.persistence.criteria.JoinType.LEFT).get("firstName")), term),
                    c.like(c.lower(r.join("assignedUser", jakarta.persistence.criteria.JoinType.LEFT).get("lastName")), term),
                    c.like(c.lower(r.join("assignedUser", jakarta.persistence.criteria.JoinType.LEFT).get("email")), term)));
        }
        Set<String> allowed = Set.of("id", "createdAt", "updatedAt", "status", "errorCode", "nextEscalationAt");
        String sortField = allowed.contains(sort) ? sort : "createdAt";
        Sort order = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC, sortField);
        Page<Incident> result = incidents.findAll(spec, PageRequest.of(Math.max(0,page), Math.max(1,Math.min(size,100)), order));
        LocalDateTime now = LocalDateTime.now();
        return result.map(i -> toAdminIncident(i, now));
    }

    @Transactional(readOnly = true)
    public AdminIncidentDetailsResponse getIncident(UUID id) {
        Incident incident = incidents.findById(id).orElseThrow(() -> new NoSuchElementException("Incident not found"));
        var timeline = events.findAllByIncident_IdOrderByCreatedAtAsc(id).stream()
                .map(e -> new IncidentEventResponse(e.getId(), e.getEventType(), e.getDescription(), e.getCreatedAt())).toList();
        var alertList = alerts.findAllByIncident_IdOrderByReceivedAtAsc(id).stream()
                .map(a -> new AlertResponse(a.getId(), a.getErrorCode(), a.getMessage(), a.getReceivedAt(), id)).toList();
        var eligible = users.findAllByTeam_Id(incident.getService().getTeam().getId()).stream()
                .map(u -> new UserResponse(u.getId(), u.getFirstName(), u.getLastName(), u.getEmail(),
                        u.getTeam().getId(), u.getTeam().getName(), u.getRole())).toList();
        return new AdminIncidentDetailsResponse(toAdminIncident(incident, LocalDateTime.now()), alertList, timeline, eligible);
    }

    @Transactional
    public AdminIncidentResponse reassign(UUID id, UUID userId, Authentication actor) {
        Incident incident = incidents.findByIdForUpdate(id).orElseThrow(() -> new NoSuchElementException("Incident not found"));
        if (incident.getStatus() == IncidentStatus.RESOLVED) throw new ConflictException("Resolved incidents cannot be reassigned");
        User next = users.findById(userId).orElseThrow(() -> new NoSuchElementException("User not found"));
        if (!next.getTeam().getId().equals(incident.getService().getTeam().getId()))
            throw new ConflictException("Selected user must belong to the incident service team");
        String previous = displayName(incident.getAssignedUser());
        UUID previousId = incident.getAssignedUser()==null?null:incident.getAssignedUser().getId();
        if (next.getId().equals(previousId)) throw new ConflictException("Incident is already assigned to this user");
        incident.setAssignedUser(next);
        if (incident.getStatus() == IncidentStatus.OPEN) {
            var policy = incident.getService().getTeam().getEscalationPolicy();
            if (policy != null) {
                var level = policy.getLevels().stream().filter(l -> l.getUser().getId().equals(next.getId()))
                        .max(Comparator.comparingInt(EscalationLevel::getLevel)).orElse(null);
                if (level != null) {
                    incident.setCurrentEscalationLevel(level.getLevel());
                    boolean further = policy.getLevels().stream().anyMatch(l -> l.getLevel() > level.getLevel()
                            && !l.getUser().getId().equals(next.getId()));
                    incident.setNextEscalationAt(further ? LocalDateTime.now().plusMinutes(level.getTimeoutMinutes()) : null);
                }
            }
        }
        incidents.save(incident);
        IncidentEvent event=new IncidentEvent(incident, IncidentEventType.ASSIGNED,
                "Manually reassigned by " + actor.getName() + " from " + previous + " (" + previousId
                        + ") to " + displayName(next) + " (" + next.getId() + ")");
        event.setActorUserId(users.findByEmailIgnoreCase(actor.getName()).map(User::getId).orElse(null));
        event.setPreviousAssigneeId(previousId); event.setNewAssigneeId(next.getId());
        incident.addEvent(event); events.save(event);
        audit.record(actor, "INCIDENT_REASSIGNED", "INCIDENT", id.toString(),
                "Incident reassigned from " + previous + " to " + displayName(next),
                "previousUserId=" + previousId + ";newUserId=" + next.getId() + ";teamId=" + next.getTeam().getId());
        return toAdminIncident(incident, LocalDateTime.now());
    }

    @Transactional
    public AdminIncidentResponse escalate(UUID id, Authentication actor) {
        Incident incident = incidents.findByIdForUpdate(id).orElseThrow(() -> new NoSuchElementException("Incident not found"));
        escalationService.escalateManually(incident, actor.getName(), LocalDateTime.now());
        audit.record(actor, "INCIDENT_ESCALATED", "INCIDENT", id.toString(), "Incident manually escalated", null);
        return toAdminIncident(incident, LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public Map<String,Object> overview(LocalDateTime from, LocalDateTime to) {
        var params = dateParams(from, to);
        String where = dateWhere("i.created_at",from,to);
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("totalIncidents", scalar("select count(*) from incidents i where 1=1" + where, params));
        for (String status : List.of("OPEN", "ACKNOWLEDGED", "RESOLVED"))
            result.put(status.toLowerCase(Locale.ROOT) + "Incidents", scalar("select count(*) from incidents i where i.status=:status" + where, with(params,"status",status)));
        result.put("unassignedIncidents", scalar("select count(*) from incidents i where i.assigned_user_id is null and i.status <> 'RESOLVED'" + where, params));
        result.put("overdueIncidents", scalar("select count(*) from incidents i where i.status='OPEN' and i.next_escalation_at < now()" + where, params));
        result.put("totalServices", scalar("select count(*) from services", Map.of()));
        result.put("healthyServices", scalar("select count(*) from services where is_active=true and last_health_status='HEALTHY'", Map.of()));
        result.put("degradedServices", scalar("select count(*) from services where is_active=true and last_health_status='DEGRADED'", Map.of()));
        result.put("unhealthyServices", scalar("select count(*) from services where is_active=true and last_health_status='UNHEALTHY'", Map.of()));
        result.put("mttaMinutes", average("select avg(extract(epoch from (a.ack_at-i.created_at)))/60.0 from incidents i join lateral (select min(e.created_at) ack_at from incident_events e where e.incident_id=i.id and e.event_type='ACKNOWLEDGED') a on a.ack_at >= i.created_at where 1=1" + where, params));
        result.put("mttrMinutes", average("select avg(extract(epoch from (i.resolved_at-i.created_at)))/60.0 from incidents i where i.resolved_at is not null and i.resolved_at >= i.created_at" + where, params));
        long total = ((Number) result.get("totalIncidents")).longValue();
        long resolved = ((Number) result.get("resolvedIncidents")).longValue();
        result.put("resolutionRate", total == 0 ? 0.0 : Math.round(resolved * 1000.0 / total) / 10.0);
        result.put("trend", trend(from, to));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String,Object> analytics(LocalDateTime from, LocalDateTime to) {
        var p = dateParams(from,to); String where = dateWhere("i.created_at",from,to);
        Map<String,Object> data = new LinkedHashMap<>();
        data.put("status", jdbc.queryForList("select status, count(*) total from incidents i where 1=1"+where+" group by status order by status", p));
        data.put("byService", jdbc.queryForList("select s.id, s.name label, count(i.id) total from incidents i join services s on s.id=i.service_id where 1=1"+where+" group by s.id,s.name order by total desc limit 20", p));
        data.put("byTeam", jdbc.queryForList("select t.id,t.name label,count(i.id) total from incidents i join services s on s.id=i.service_id join teams t on t.id=s.team_id where 1=1"+where+" group by t.id,t.name order by total desc limit 20", p));
        data.put("byUser", jdbc.queryForList("select u.id, concat(u.first_name,' ',u.last_name) label,count(i.id) total from incidents i join users u on u.id=i.assigned_user_id where 1=1"+where+" group by u.id,u.first_name,u.last_name order by total desc limit 20", p));
        data.put("errorCodes", jdbc.queryForList("select i.error_code label,count(*) total from incidents i where 1=1"+where+" group by i.error_code order by total desc limit 15", p));
        data.put("repeated", jdbc.queryForList("select s.name service, i.error_code, count(*) total from incidents i join services s on s.id=i.service_id where 1=1"+where+" group by s.name,i.error_code having count(*)>1 order by total desc limit 20", p));
        data.put("trend", trend(from,to));
        data.put("mttaByTeam", jdbc.queryForList("select t.name label, avg(extract(epoch from (a.ack_at-i.created_at)))/60.0 minutes from incidents i join services s on s.id=i.service_id join teams t on t.id=s.team_id join lateral (select min(e.created_at) ack_at from incident_events e where e.incident_id=i.id and e.event_type='ACKNOWLEDGED') a on a.ack_at >= i.created_at where 1=1"+where+" group by t.name order by minutes", p));
        data.put("mttrByTeam", jdbc.queryForList("select t.name label, avg(extract(epoch from (i.resolved_at-i.created_at)))/60.0 minutes from incidents i join services s on s.id=i.service_id join teams t on t.id=s.team_id where i.resolved_at is not null and i.resolved_at>=i.created_at"+where+" group by t.name order by minutes", p));
        data.put("mttaByUser", jdbc.queryForList("select concat(u.first_name,' ',u.last_name) label, avg(extract(epoch from (a.ack_at-i.created_at)))/60.0 minutes from incidents i join lateral (select e.actor_user_id,min(e.created_at) ack_at from incident_events e where e.incident_id=i.id and e.event_type='ACKNOWLEDGED' group by e.actor_user_id order by min(e.created_at) limit 1) a on a.ack_at >= i.created_at join users u on u.id=a.actor_user_id where 1=1"+where+" group by u.id,u.first_name,u.last_name order by minutes", p));
        data.put("mttrByUser", jdbc.queryForList("select concat(u.first_name,' ',u.last_name) label, avg(extract(epoch from (i.resolved_at-i.created_at)))/60.0 minutes from incidents i join lateral (select e.actor_user_id,min(e.created_at) resolved_event_at from incident_events e where e.incident_id=i.id and e.event_type='RESOLVED' group by e.actor_user_id order by min(e.created_at) desc limit 1) r on true join users u on u.id=r.actor_user_id where i.resolved_at is not null and i.resolved_at>=i.created_at"+where+" group by u.id,u.first_name,u.last_name order by minutes", p));
        return data;
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> teamPerformance() {
        return jdbc.queryForList("""
            select t.id,t.name,
            count(distinct i.id) total_incidents,
            count(distinct i.id) filter(where i.status='OPEN') open_incidents,
            count(distinct i.id) filter(where i.status='ACKNOWLEDGED') acknowledged_incidents,
            count(distinct i.id) filter(where i.status='RESOLVED') resolved_incidents,
            count(distinct i.id) filter(where i.assigned_user_id is null and i.status<>'RESOLVED') unassigned_incidents,
            count(distinct u.id) filter(where u.role='USER') active_users,
            avg(extract(epoch from (a.ack_at-i.created_at))/60.0) mtta_minutes,
            avg(extract(epoch from (i.resolved_at-i.created_at))/60.0) filter(where i.resolved_at is not null and i.resolved_at>=i.created_at) mttr_minutes
            from teams t left join services s on s.team_id=t.id left join incidents i on i.service_id=s.id
            left join users u on u.team_id=t.id left join lateral (select min(e.created_at) ack_at from incident_events e where e.incident_id=i.id and e.event_type='ACKNOWLEDGED') a on a.ack_at>=i.created_at
            group by t.id,t.name order by t.name
            """, Map.of());
    }

    @Transactional(readOnly = true)
    public Map<String,Object> teamDetails(UUID teamId) {
        var team = teams.findById(teamId).orElseThrow(() -> new NoSuchElementException("Team not found"));
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("id", team.getId()); result.put("name", team.getName());
        result.put("metrics",jdbc.queryForMap("""
                select count(distinct i.id) total_incidents,
                count(distinct i.id) filter(where i.status in ('OPEN','ACKNOWLEDGED')) active_workload,
                count(distinct i.id) filter(where i.status='RESOLVED') resolved_incidents,
                avg(extract(epoch from (a.ack_at-i.created_at))/60.0) mtta_minutes,
                avg(extract(epoch from (i.resolved_at-i.created_at))/60.0) filter(where i.resolved_at is not null and i.resolved_at>=i.created_at) mttr_minutes,
                case when count(distinct i.id)=0 then 0 else 100.0*count(distinct i.id) filter(where i.status='RESOLVED')/count(distinct i.id) end resolution_rate
                from services s left join incidents i on i.service_id=s.id
                left join lateral (select min(e.created_at) ack_at from incident_events e where e.incident_id=i.id and e.event_type='ACKNOWLEDGED') a on a.ack_at>=i.created_at
                where s.team_id=:id
                """,Map.of("id",teamId)));
        result.put("members", users.findAllByTeam_Id(teamId).stream().map(u -> Map.of("id",u.getId(),"name",u.getFirstName()+" "+u.getLastName(),"email",u.getEmail(),"role",u.getRole().name())).toList());
        result.put("incidents", jdbc.queryForList("select i.id,i.error_code,i.status,i.created_at,i.resolved_at,u.email assigned_user from incidents i join services s on s.id=i.service_id left join users u on u.id=i.assigned_user_id where s.team_id=:id order by i.created_at desc limit 100", Map.of("id",teamId)));
        return result;
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> userPerformance() {
        return jdbc.queryForList("""
            select u.id,u.first_name,u.last_name,u.email,t.name team,
            count(i.id) total_assigned,
            count(i.id) filter(where i.status='OPEN') incoming,
            count(i.id) filter(where i.status='ACKNOWLEDGED') acknowledged,
            count(i.id) filter(where i.status='RESOLVED') resolved,
            count(i.id) filter(where i.status in ('OPEN','ACKNOWLEDGED')) active_workload,
            (select avg(extract(epoch from (a.ack_at-ia.created_at))/60.0) from incidents ia join lateral
                (select e.actor_user_id,min(e.created_at) ack_at from incident_events e where e.incident_id=ia.id and e.event_type='ACKNOWLEDGED' group by e.actor_user_id order by min(e.created_at) limit 1) a on a.ack_at>=ia.created_at where a.actor_user_id=u.id) mtta_minutes,
            (select avg(extract(epoch from (ir.resolved_at-ir.created_at))/60.0) from incidents ir join lateral
                (select e.actor_user_id,max(e.created_at) resolved_event_at from incident_events e where e.incident_id=ir.id and e.event_type='RESOLVED' group by e.actor_user_id order by max(e.created_at) desc limit 1) r on r.actor_user_id=u.id where ir.resolved_at is not null and ir.resolved_at>=ir.created_at) mttr_minutes
            from users u join teams t on t.id=u.team_id left join incidents i on i.assigned_user_id=u.id
            group by u.id,u.first_name,u.last_name,u.email,t.name order by t.name,u.last_name,u.first_name
            """, Map.of());
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> services() {
        return jdbc.queryForList("select s.id,s.name,s.description,s.base_url,s.health_check_path,s.is_active,s.last_health_status,s.last_health_check_at,s.last_successful_health_check_at,s.health_response_time_ms,s.last_health_error,t.name team, (select count(*) from incidents i where i.service_id=s.id and i.status in ('OPEN','ACKNOWLEDGED')) active_incidents from services s join teams t on t.id=s.team_id order by s.name", Map.of()).stream().map(row -> {
            Map<String,Object> safe=new LinkedHashMap<>(row);
            Object raw=safe.remove("base_url");
            safe.put("has_health_url",raw!=null && !raw.toString().isBlank());
            safe.put("safe_health_url",safeUrl(raw==null?null:raw.toString()));
            return safe;
        }).toList();
    }

    @Transactional(readOnly = true)
    public Map<String,Object> serviceDetails(UUID id) {
        Services service=services.findById(id).orElseThrow(()->new NoSuchElementException("Service not found"));
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("id",service.getId());result.put("name",service.getName());result.put("description",service.getDescription());
        result.put("team",service.getTeam().getName());result.put("teamId",service.getTeam().getId());result.put("active",service.isActive());
        result.put("healthStatus",service.isActive()?(service.getLastHealthStatus()==null?ServiceHealthStatus.UNKNOWN:service.getLastHealthStatus()):ServiceHealthStatus.INACTIVE);
        result.put("healthCheckPath",service.getHealthCheckPath());result.put("lastCheckAt",service.getLastHealthCheckAt());
        result.put("lastSuccessfulCheckAt",service.getLastSuccessfulHealthCheckAt());result.put("responseTimeMs",service.getHealthResponseTimeMs());result.put("lastError",service.getLastHealthError());
        result.put("activeIncidents",jdbc.queryForList("select id,error_code,description,status,created_at,assigned_user_id from incidents where service_id=:id and status in ('OPEN','ACKNOWLEDGED') order by created_at desc",Map.of("id",id)));
        result.put("recentIncidents",jdbc.queryForList("select id,error_code,status,created_at,resolved_at from incidents where service_id=:id order by created_at desc limit 20",Map.of("id",id)));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String,Object> configuration() {
        return Map.of(
                "teams", teams.findAll().stream().map(t -> Map.of("id",t.getId(),"name",t.getName())).toList(),
                "users", users.findAll().stream().map(u -> Map.of("id",u.getId(),"name",u.getFirstName()+" "+u.getLastName(),"email",u.getEmail(),"role",u.getRole().name(),"team",u.getTeam().getName(),"teamId",u.getTeam().getId())).toList(),
                "services", services().stream().map(s -> Map.of("id",s.get("id"),"name",s.get("name"),"team",s.get("team"),"active",s.get("is_active"))).toList());
    }

    @Transactional
    public Object createTeam(com.example.demo.dto.CreateTeam request, Authentication actor) {
        var created=teamService.createTeam(request);
        audit.record(actor,"TEAM_CREATED","TEAM",created.getId().toString(),"Team created: "+created.getName(),null);
        return created;
    }
    @Transactional
    public Object updateTeam(UUID id,com.example.demo.dto.UpdateTeam request,Authentication actor) {
        var updated=teamService.updateTeam(id,request.name());
        audit.record(actor,"TEAM_UPDATED","TEAM",id.toString(),"Team updated: "+updated.getName(),null);
        return updated;
    }
    @Transactional
    public Object createService(com.example.demo.dto.CreateService request, Authentication actor) {
        var created=serviceService.createService(request);
        audit.record(actor,"SERVICE_CREATED","SERVICE",created.getId().toString(),"Service created: "+created.getName(),null);
        return Map.of("id",created.getId(),"name",created.getName());
    }
    @Transactional
    public Object createUser(com.example.demo.dto.CreateUser request, Authentication actor) {
        var created=userService.createUser(request);
        Integer escalationLevel = null;
        if (request.getEscalationTimeoutMinutes() != null) {
            var levelRequest = new com.example.demo.dto.AddEscalationLevelRequest();
            levelRequest.setUserId(created.getId());
            levelRequest.setTimeoutMinutes(request.getEscalationTimeoutMinutes());
            escalationLevel = escalationPolicyService.addEscalationLevel(request.getTeamId(), levelRequest);
            created.setEscalationLevel(escalationLevel);
        }
        String auditDescription = "User created: " + created.getEmail()
                + (escalationLevel == null ? "" : "; escalation level " + escalationLevel + " assigned");
        audit.record(actor,"USER_CREATED","USER",created.getId().toString(),auditDescription,null);
        return created;
    }
    @Transactional
    public void setUserRole(UUID id, com.example.demo.dto.SetUserRoleRequest request, Authentication actor) {
        userService.setUserRole(id,request.getRole());
        audit.record(actor,"USER_ROLE_CHANGED","USER",id.toString(),"User role changed to "+request.getRole(),null);
    }
    @Transactional
    public void setUserPassword(UUID id, com.example.demo.dto.SetUserPasswordRequest request, Authentication actor) {
        userService.setUserPassword(id,request.getPassword());
        audit.record(actor,"USER_PASSWORD_RESET","USER",id.toString(),"User password reset",null);
    }
    @Transactional
    public void deleteUser(UUID id, Authentication actor) {
        var email=users.findById(id).map(User::getEmail).orElseThrow(()->new NoSuchElementException("User not found"));
        userService.deleteUser(id);
        audit.record(actor,"USER_DELETED","USER",id.toString(),"User deleted: "+email,null);
    }
    @Transactional
    public void deleteTeam(UUID id, Authentication actor) {
        String name=teams.findById(id).map(Team::getName).orElseThrow(()->new NoSuchElementException("Team not found"));
        teamService.deleteTeam(id);
        audit.record(actor,"TEAM_DELETED","TEAM",id.toString(),"Team deleted: "+name,null);
    }
    @Transactional
    public void deleteService(UUID id, Authentication actor) {
        var name=services.findById(id).map(Services::getName).orElseThrow(()->new NoSuchElementException("Service not found"));
        serviceService.deleteService(id);
        audit.record(actor,"SERVICE_DELETED","SERVICE",id.toString(),"Service deleted: "+name,null);
    }
    @Transactional
    public void updateService(UUID id, com.example.demo.dto.UpdateService request, Authentication actor) {
        var service=serviceService.updateService(id,request);
        audit.record(actor,request.isActive()?"SERVICE_UPDATED":"SERVICE_DEACTIVATED","SERVICE",id.toString(),"Service settings updated: "+service.getName(),null);
    }
    @Transactional
    public void setServiceActive(UUID id, boolean active, Authentication actor) {
        Services service=services.findByIdForUpdate(id).orElseThrow(()->new NoSuchElementException("Service not found"));
        service.setActive(active);
        if (!active) service.setLastHealthStatus(ServiceHealthStatus.INACTIVE);
        audit.record(actor,active?"SERVICE_ACTIVATED":"SERVICE_DEACTIVATED","SERVICE",id.toString(),
                active?"Service activated: "+service.getName():"Service deactivated: "+service.getName(),null);
    }

    public Map<String,Object> healthCheck(UUID serviceId, Authentication actor) {
        var result = monitoring.requestCheck(serviceId);
        audit.record(actor,"SERVICE_HEALTH_CHECK","SERVICE",serviceId.toString(),"Health check requested",null);
        return result;
    }

    public void updateHealthPath(UUID serviceId, String path, Authentication actor) {
        monitoring.updatePath(serviceId,path);
        audit.record(actor,"SERVICE_HEALTH_CONFIG_UPDATED","SERVICE",serviceId.toString(),"Health-check path updated",null);
    }
    public void updateHealthTarget(UUID serviceId,String baseUrl,String path,Authentication actor) {
        monitoring.updateTarget(serviceId,baseUrl,path);
        audit.record(actor,"SERVICE_HEALTH_CONFIG_UPDATED","SERVICE",serviceId.toString(),"Health-check target updated",null);
    }

    private List<Map<String,Object>> trend(LocalDateTime from, LocalDateTime to) {
        LocalDateTime end = to == null ? LocalDateTime.now() : to;
        LocalDateTime start = from == null ? jdbc.queryForObject("select coalesce(min(created_at), now() - interval '30 days') from incidents", Map.of(), LocalDateTime.class) : from;
        String bucket = Duration.between(start,end).toDays() > 120 ? "month" : "day";
        var p = new MapSqlParameterSource("from",start).addValue("to",end);
        var created = jdbc.queryForList("select date_trunc('"+bucket+"',created_at) bucket,count(*) total from incidents where created_at>=:from and created_at<=:to group by bucket order by bucket",p);
        var resolved = jdbc.queryForList("select date_trunc('"+bucket+"',resolved_at) bucket,count(*) total from incidents where resolved_at is not null and resolved_at>=:from and resolved_at<=:to group by bucket order by bucket",p);
        return List.of(Map.of("created",created,"resolved",resolved,"bucket",bucket));
    }

    private AdminIncidentResponse toAdminIncident(Incident i, LocalDateTime now) {
        var service = i.getService(); var team = service.getTeam(); var user = i.getAssignedUser();
        return new AdminIncidentResponse(i.getId(),i.getErrorCode(),i.getDescription(),service.getName(),service.getId(),
                team.getName(),team.getId(),i.getStatus(),displayName(user),user==null?null:user.getId(),
                i.getCurrentEscalationLevel(),i.getCreatedAt(),i.getUpdatedAt(),i.getResolvedAt(),i.getNextEscalationAt(),
                i.getStatus()==IncidentStatus.OPEN && i.getNextEscalationAt()!=null && i.getNextEscalationAt().isBefore(now));
    }
    private String displayName(User u) { return u==null?"Unassigned":u.getFirstName()+" "+u.getLastName(); }
    private String safeUrl(String raw) {
        if(raw==null || raw.isBlank()) return "";
        try { var uri=java.net.URI.create(raw); return uri.getScheme()+"://"+uri.getHost()+(uri.getPort()>0?":"+uri.getPort():"")+(uri.getRawPath()==null?"":uri.getRawPath()); }
        catch(Exception ignored) { return "Invalid stored URL"; }
    }
    private Object scalar(String sql, Map<String,?> params) { return jdbc.queryForObject(sql, params, Long.class); }
    private Double average(String sql, Map<String,?> params) { return jdbc.queryForObject(sql, params, Double.class); }
    private Map<String,Object> dateParams(LocalDateTime from, LocalDateTime to) { Map<String,Object> p=new HashMap<>();if(from!=null)p.put("from",from);if(to!=null)p.put("to",to);return p; }
    private String dateWhere(String column,LocalDateTime from,LocalDateTime to) { return (from==null?"":" and "+column+">=:from")+(to==null?"":" and "+column+"<=:to"); }
    private Map<String,Object> with(Map<String,?> source,String key,Object value) { Map<String,Object> m=new HashMap<>(source);m.put(key,value);return m; }
}
