package com.example.demo.repository;

import com.example.demo.entity.Alert;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;
import java.util.List;

public interface AlertRepository extends JpaRepository<Alert, UUID> {
    List<Alert> findAllByIncident_IdOrderByReceivedAtAsc(UUID incidentId);
}
