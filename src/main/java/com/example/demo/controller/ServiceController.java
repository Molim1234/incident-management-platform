package com.example.demo.controller;

import com.example.demo.dto.CreateService;
import com.example.demo.dto.ServiceHealthResponse;
import com.example.demo.dto.UpdateService;
import com.example.demo.entity.Services;
import com.example.demo.service.ServiceService;
import com.example.demo.service.AuditLogService;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/services")
public class ServiceController {

    private final ServiceService serviceService;
    private final AuditLogService auditLogService;

    public ServiceController(ServiceService serviceService, AuditLogService auditLogService) {
        this.serviceService = serviceService;
        this.auditLogService = auditLogService;
    }


    @GetMapping
    public List<Services> getAllServices(){
        return serviceService.getAllServices();
    }

    @PostMapping
    public Services createService(@RequestBody @Valid CreateService createService, Authentication actor){
        Services created=serviceService.createService(createService);
        auditLogService.record(actor,"SERVICE_CREATED","SERVICE",created.getId().toString(),"Service created: "+created.getName(),null);
        return created;
    }

    @GetMapping("/{uuid}")
    public Services getService(@PathVariable UUID uuid){
        return serviceService.getService(uuid);
    }

    @PutMapping("/{uuid}")
    public Services updateService(@PathVariable UUID uuid, @RequestBody @Valid UpdateService updateService, Authentication actor){
        Services updated=serviceService.updateService(uuid, updateService);
        auditLogService.record(actor,updateService.isActive()?"SERVICE_UPDATED":"SERVICE_DEACTIVATED","SERVICE",uuid.toString(),"Service settings updated: "+updated.getName(),null);
        return updated;
    }

    @DeleteMapping("/{uuid}")
    public Services deleteService(@PathVariable UUID uuid, Authentication actor){
        Services deleted=serviceService.deleteService(uuid);
        auditLogService.record(actor,"SERVICE_DELETED","SERVICE",uuid.toString(),"Service deleted: "+deleted.getName(),null);
        return deleted;
    }

    @GetMapping("/health")
    public List<ServiceHealthResponse> getServicesHealth(){
        return serviceService.getServicesHealth();
    }
}

