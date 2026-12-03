package com.example.demo.repository;

import com.example.demo.entity.IncidentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.example.demo.entity.IncidentEventType;

public interface IncidentEventRepository extends JpaRepository<IncidentEvent, UUID> {

    List<IncidentEvent> findAllByIncident_IdOrderByCreatedAtAsc(UUID incidentId);

    List<IncidentEvent> findAllByIncident_IdInOrderByCreatedAtAsc(List<UUID> incidentIds);

    Optional<IncidentEvent> findFirstByIncident_IdAndEventTypeOrderByCreatedAtDesc(UUID incidentId, IncidentEventType eventType);

}
