package com.loguard.processing.system;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HealthTest {

    @Test
    void serviceStatusFromProbeAndLatency() {
        assertEquals("DOWN", HealthStatus.service(null, 40L, 1000));
        assertEquals("UP", HealthStatus.service(4L, 48L, 1000));
        assertEquals("UP", HealthStatus.service(4L, null, 1000));
        assertEquals("DEGRADED", HealthStatus.service(5L, 1140L, 1000));
        assertEquals("DEGRADED", HealthStatus.service(5L, 1000L, 1000));
    }

    @Test
    void overallStatus() {
        assertEquals("UP", HealthStatus.overall(true, true, List.of("UP", "UP")));
        assertEquals("DEGRADED", HealthStatus.overall(true, true, List.of("UP", "DEGRADED")));
        assertEquals("DEGRADED", HealthStatus.overall(true, false, List.of("UP")));
        assertEquals("DOWN", HealthStatus.overall(false, true, List.of("UP")));
    }

    @Test
    void monitoredServicesAreParsedAndHostnamesChecked() {
        List<MonitoredServices.Service> services = MonitoredServices.parse("auth-service=udp, api-service=http,bad/host=udp,web-service");
        assertEquals(3, services.size());
        assertEquals("UDP", services.get(0).transport());
        assertEquals("http://api-service:8080/health", services.get(1).healthUrl());
        assertEquals("?", services.get(2).transport());
        assertEquals(3, MonitoredServices.parse(null).size());
    }
}
