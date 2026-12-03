package com.example.demo.service;

import com.example.demo.entity.IncidentStatus;
import com.example.demo.entity.ServiceHealthStatus;
import com.example.demo.entity.Services;
import com.example.demo.exception.ConflictException;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.ServiceRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

@Service
public class ServiceMonitoringService {
    private final ServiceRepository services;
    private final IncidentRepository incidents;
    private final TransactionTemplate transactionTemplate;
    private final Executor healthCheckExecutor;
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    @Value("${app.health-check.timeout-ms:3000}") private int timeoutMs;

    public ServiceMonitoringService(ServiceRepository services, IncidentRepository incidents,
                                    PlatformTransactionManager transactionManager,
                                    @Qualifier("healthCheckExecutor") Executor healthCheckExecutor) {
        this.services = services;
        this.incidents = incidents;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.healthCheckExecutor = healthCheckExecutor;
    }

    @Scheduled(fixedDelayString = "${app.health-check.interval-ms:60000}")
    public void scheduleChecks() {
        services.findAll().stream().filter(Services::isActive)
                .filter(service -> service.getBaseUrl()!=null && !service.getBaseUrl().isBlank())
                .map(Services::getId).forEach(this::scheduleOne);
    }

    private void scheduleOne(UUID id) {
        if (!inFlight.add(id)) return;
        try {
            CompletableFuture.runAsync(() -> checkNow(id),healthCheckExecutor)
                    .whenComplete((ignored,error) -> inFlight.remove(id));
        } catch (RejectedExecutionException rejected) { inFlight.remove(id); }
    }

    public Map<String,Object> requestCheck(UUID id) {
        if (!services.existsById(id)) throw new NoSuchElementException("Service not found");
        scheduleOne(id);
        return Map.of("serviceId",id,"queued",true,"message","Health check queued");
    }

    public Map<String,Object> checkNow(UUID id) {
        Services snapshot = transactionTemplate.execute(status -> services.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Service not found")));
        if (snapshot == null) throw new NoSuchElementException("Service not found");
        HealthResult result;
        if (!snapshot.isActive()) {
            result = new HealthResult(ServiceHealthStatus.INACTIVE, null, null, null, "Service is inactive");
        } else if (snapshot.getBaseUrl()==null || snapshot.getBaseUrl().isBlank()) {
            result = new HealthResult(ServiceHealthStatus.UNKNOWN, null, null, null, "No health-check base URL is configured");
        } else {
            result = performCheck(snapshot);
        }
        HealthResult finalResult=result;
        return transactionTemplate.execute(status -> {
            Services current=services.findByIdForUpdate(id).orElseThrow(() -> new NoSuchElementException("Service not found"));
            if (current.isActive()!=snapshot.isActive()
                    || !Objects.equals(current.getBaseUrl(),snapshot.getBaseUrl())
                    || !Objects.equals(current.getHealthCheckPath(),snapshot.getHealthCheckPath())) {
                return result(current,current.getHealthResponseTimeMs()==null?0:current.getHealthResponseTimeMs());
            }
            current.setLastHealthStatus(current.isActive()?finalResult.status():ServiceHealthStatus.INACTIVE);
            current.setLastHealthCheckAt(LocalDateTime.now());
            current.setHealthResponseTimeMs(finalResult.responseTimeMs());
            current.setLastHealthError(current.isActive()?finalResult.error():"Service is inactive");
            if (current.isActive() && finalResult.status()!=ServiceHealthStatus.UNHEALTHY
                    && finalResult.status()!=ServiceHealthStatus.UNKNOWN && finalResult.status()!=ServiceHealthStatus.INACTIVE) {
                current.setLastSuccessfulHealthCheckAt(LocalDateTime.now());
            }
            return result(current, current.getHealthResponseTimeMs()==null?0:current.getHealthResponseTimeMs());
        });
    }

    @Transactional
    public void updatePath(UUID id, String path) {
        if (path == null || path.isBlank() || path.length()>300 || !path.startsWith("/")
                || path.startsWith("//") || path.contains("..") || path.contains("\\")
                || path.contains("?") || path.contains("#")) throw new ConflictException("Health-check path must be a safe relative path starting with /");
        Services service = services.findByIdForUpdate(id).orElseThrow(() -> new NoSuchElementException("Service not found"));
        service.setHealthCheckPath(path);
    }

    public void updateTarget(UUID id,String baseUrl,String path) {
        String normalized=baseUrl==null || baseUrl.isBlank()?null:baseUrl.trim();
        String safePath=path==null || path.isBlank()?"/":path.trim();
        if (safePath.length()>300 || !safePath.startsWith("/") || safePath.startsWith("//")
                || safePath.contains("..") || safePath.contains("\\") || safePath.contains("?") || safePath.contains("#"))
            throw new ConflictException("Health-check path must be a safe relative path starting with /");
        if (normalized!=null) {
            try {
                URI base=URI.create(normalized);
                if (base.getRawQuery()!=null || base.getRawFragment()!=null || base.getUserInfo()!=null)
                    throw new IllegalArgumentException("Health-check URL cannot contain credentials, query, or fragment data");
                String prefix=base.getRawPath()==null?"":base.getRawPath().replaceAll("/+$","");
                validatePublicTarget(URI.create(base.getScheme()+"://"+base.getRawAuthority()+prefix+safePath));
            }
            catch (Exception ex) { throw new ConflictException(safeFailure(ex)); }
        }
        transactionTemplate.executeWithoutResult(status -> {
            Services service=services.findByIdForUpdate(id).orElseThrow(() -> new NoSuchElementException("Service not found"));
            service.setBaseUrl(normalized); service.setHealthCheckPath(safePath);
            service.setLastHealthStatus(ServiceHealthStatus.UNKNOWN);
            service.setLastSuccessfulHealthCheckAt(null);
            service.setLastHealthError(null); service.setHealthResponseTimeMs(null);
        });
    }

    private HealthResult performCheck(Services service) {
        long start=System.nanoTime();
        try {
            URI uri=targetUri(service);
            validatePublicTarget(uri);
            Duration timeout=Duration.ofMillis(Math.max(500,Math.min(timeoutMs,10000)));
            HttpClient client=HttpClient.newBuilder().connectTimeout(timeout)
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            HttpRequest request=HttpRequest.newBuilder(uri).timeout(timeout)
                    .header("Accept","*/*").GET().build();
            HttpResponse<Void> response=client.send(request,HttpResponse.BodyHandlers.discarding());
            long elapsed=Duration.ofNanos(System.nanoTime()-start).toMillis();
            if(response.statusCode()>=200 && response.statusCode()<300) {
                long active=incidents.numberOfOpenAndAcknowledgedByServiceId(service.getId(),List.of(IncidentStatus.OPEN,IncidentStatus.ACKNOWLEDGED));
                return new HealthResult(active>0?ServiceHealthStatus.DEGRADED:ServiceHealthStatus.HEALTHY,elapsed,null,LocalDateTime.now(),null);
            } else {
                return new HealthResult(ServiceHealthStatus.UNHEALTHY,elapsed,null,null,"Health check returned HTTP " + response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failed("Health check interrupted",start);
        } catch (Exception e) {
            return failed(safeFailure(e),start);
        }
    }

    private URI targetUri(Services service) {
        URI base=URI.create(service.getBaseUrl().trim());
        String path=service.getHealthCheckPath()==null?"/":service.getHealthCheckPath();
        if (!path.startsWith("/") || path.startsWith("//") || base.getRawQuery()!=null || base.getRawFragment()!=null || base.getUserInfo()!=null)
            throw new IllegalArgumentException("Invalid health-check URL or path");
        String prefix = base.getRawPath() == null ? "" : base.getRawPath().replaceAll("/+$", "");
        return URI.create(base.getScheme()+"://"+base.getRawAuthority()+prefix+path);
    }

    private void validatePublicTarget(URI uri) throws Exception {
        if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme()))
            throw new IllegalArgumentException("Only HTTP and HTTPS health checks are supported");
        if(uri.getHost()==null || uri.getUserInfo()!=null || uri.getRawQuery()!=null || uri.getRawFragment()!=null || uri.getPort()>65535
                || (uri.getPort()!=-1 && uri.getPort()!=80 && uri.getPort()!=443))
            throw new IllegalArgumentException("Invalid health-check URL");
        String host=uri.getHost();
        if(host.equalsIgnoreCase("localhost") || host.endsWith(".localhost") || host.equalsIgnoreCase("metadata.google.internal"))
            throw new IllegalArgumentException("Health-check destination is not allowed");
        for(InetAddress address:InetAddress.getAllByName(host)) {
            if(address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress() || address.isMulticastAddress())
                throw new IllegalArgumentException("Health-check destination resolves to a private or local address");
            byte[] raw=address.getAddress();
            if(raw.length==4) {
                int a=raw[0]&255,b=raw[1]&255;
                int c=raw[2]&255;
                if(a==0 || a==10 || a==127 || a>=224 || (a==100 && b>=64 && b<=127)
                        || (a==172 && b>=16 && b<=31) || (a==192 && b==168)
                        || (a==169 && b==254) || (a==192 && b==0 && c==0) || (a==192 && b==0 && c==2)
                        || (a==198 && (b==18 || b==19)) || (a==198 && b==51 && c==100)
                        || (a==203 && b==0 && c==113))
                    throw new IllegalArgumentException("Health-check destination is not globally routable");
            } else if (raw.length==16 && (raw[0]&0xfe)==0xfc) {
                throw new IllegalArgumentException("Health-check destination resolves to a private IPv6 address");
            }
        }
    }

    private HealthResult failed(String reason,long start) {
        return new HealthResult(ServiceHealthStatus.UNHEALTHY,Duration.ofNanos(System.nanoTime()-start).toMillis(),null,null,
                reason.length()>500?reason.substring(0,500):reason);
    }
    private String safeFailure(Exception e) {
        if(e instanceof UnknownHostException) return "Health-check host could not be resolved";
        if(e instanceof HttpTimeoutException) return "Health check timed out";
        if(e instanceof IllegalArgumentException) return e.getMessage();
        if(e instanceof ConnectException) return "Health-check connection failed";
        return "Health-check request failed";
    }
    private Map<String,Object> result(Services s,long elapsed) {
        return Map.of("serviceId",s.getId(),"status",s.getLastHealthStatus(),"checkedAt",s.getLastHealthCheckAt()==null?"":s.getLastHealthCheckAt(),"responseTimeMs",elapsed,"lastError",s.getLastHealthError()==null?"":s.getLastHealthError());
    }

    private record HealthResult(ServiceHealthStatus status,Long responseTimeMs,LocalDateTime lastCheckAt,
                                LocalDateTime lastSuccessfulCheckAt,String error) {}

}
