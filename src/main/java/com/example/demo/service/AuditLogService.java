package com.example.demo.service;

import com.example.demo.dto.AuditLogResponse;
import com.example.demo.entity.AuditLogEntry;
import com.example.demo.repository.AuditLogRepository;
import com.example.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditLogService {
    private final AuditLogRepository repository;
    private final UserRepository userRepository;

    @Transactional
    public void record(Authentication actor, String action, String entityType, String entityId,
                       String description, String safeMetadata) {
        String email = actor != null && actor.isAuthenticated() ? actor.getName() : "system";
        UUID actorId = userRepository.findByEmailIgnoreCase(email).map(user -> user.getId()).orElse(null);
        record(actorId, email, action, entityType, entityId, description, safeMetadata);
    }

    @Transactional
    public void record(UUID actorId, String actorEmail, String action, String entityType, String entityId,
                       String description, String safeMetadata) {
        repository.save(new AuditLogEntry(actorId, actorEmail == null ? "system" : actorEmail,
                action, entityType, entityId, description, safeMetadata));
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> search(String actor, String action, String entityType, String query,
                                         LocalDateTime from, LocalDateTime to, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        Specification<AuditLogEntry> spec = Specification.where((Specification<AuditLogEntry>) null);
        if (actor != null && !actor.isBlank()) spec = spec.and((r,q,cb) -> cb.like(cb.lower(r.get("actorEmail")), "%" + actor.toLowerCase() + "%"));
        if (action != null && !action.isBlank()) spec = spec.and((r,q,cb) -> cb.equal(cb.lower(r.get("actionType")), action.toLowerCase()));
        if (entityType != null && !entityType.isBlank()) spec = spec.and((r,q,cb) -> cb.equal(cb.lower(r.get("entityType")), entityType.toLowerCase()));
        if (query != null && !query.isBlank()) spec = spec.and((r,q,cb) -> cb.or(
                cb.like(cb.lower(r.get("description")), "%" + query.toLowerCase() + "%"),
                cb.like(cb.lower(r.get("entityId")), "%" + query.toLowerCase() + "%")));
        if (from != null) spec = spec.and((r,q,cb) -> cb.greaterThanOrEqualTo(r.get("createdAt"), from));
        if (to != null) spec = spec.and((r,q,cb) -> cb.lessThanOrEqualTo(r.get("createdAt"), to));
        return repository.findAll(spec, pageable).map(e -> new AuditLogResponse(e.getId(), e.getActorUserId(),
                e.getActorEmail(), e.getActionType(), e.getEntityType(), e.getEntityId(),
                e.getDescription(), e.getSafeMetadata(), e.getCreatedAt()));
    }
}
