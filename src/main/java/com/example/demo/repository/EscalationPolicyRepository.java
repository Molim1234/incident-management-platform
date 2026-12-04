package com.example.demo.repository;

import com.example.demo.entity.EscalationPolicy;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EscalationPolicyRepository extends JpaRepository<EscalationPolicy, UUID> {

    Optional<EscalationPolicy> findByTeam_Id(UUID teamId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from EscalationPolicy p where p.team.id = :teamId")
    Optional<EscalationPolicy> findByTeam_IdForUpdate(@Param("teamId") UUID teamId);

}
