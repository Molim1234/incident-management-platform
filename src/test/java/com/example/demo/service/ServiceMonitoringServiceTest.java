package com.example.demo.service;

import com.example.demo.entity.Services;
import com.example.demo.entity.ServiceHealthStatus;
import com.example.demo.exception.ConflictException;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.ServiceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ServiceMonitoringServiceTest {
    @Test
    void serviceWithoutUrlIsUnknownRatherThanHealthy() {
        ServiceRepository services=mock(ServiceRepository.class);
        IncidentRepository incidents=mock(IncidentRepository.class);
        PlatformTransactionManager tx=mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        UUID id=UUID.randomUUID(); Services service=new Services(); service.setActive(true);
        ReflectionTestUtils.setField(service,"id",id);
        when(services.findById(id)).thenReturn(Optional.of(service));
        when(services.findByIdForUpdate(id)).thenReturn(Optional.of(service));
        var monitor=new ServiceMonitoringService(services,incidents,tx,Runnable::run);

        var result=monitor.checkNow(id);

        assertEquals(ServiceHealthStatus.UNKNOWN,result.get("status"));
        assertNotNull(service.getLastHealthCheckAt());
        assertTrue(service.getLastHealthError().contains("No health-check"));
        verifyNoInteractions(incidents);
    }

    @Test
    void configuredTargetCannotUseLoopbackOrCloudMetadataAddress() {
        ServiceRepository services=mock(ServiceRepository.class);
        PlatformTransactionManager tx=mock(PlatformTransactionManager.class);
        var monitor=new ServiceMonitoringService(services,mock(IncidentRepository.class),tx,Runnable::run);

        assertThrows(ConflictException.class,()->monitor.updateTarget(UUID.randomUUID(),"http://127.0.0.1","/health"));
        assertThrows(ConflictException.class,()->monitor.updateTarget(UUID.randomUUID(),"http://169.254.169.254","/"));
        verifyNoInteractions(services);
    }

    @Test
    void targetCannotContainCredentialsOrQueryTokens() {
        ServiceMonitoringService monitor=new ServiceMonitoringService(mock(ServiceRepository.class),
                mock(IncidentRepository.class),mock(PlatformTransactionManager.class),Runnable::run);
        assertThrows(ConflictException.class,()->monitor.updateTarget(UUID.randomUUID(),
                "https://user:secret@example.com?token=private","/health"));
    }
}
