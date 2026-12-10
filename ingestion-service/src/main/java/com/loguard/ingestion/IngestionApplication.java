package com.loguard.ingestion;

import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

import java.util.Set;

/**
 * Turns on JAX-RS for ingestion.war. The WAR's context root is /ingestion, so the endpoints are
 * POST /ingestion/logs, GET /ingestion/stats and GET /ingestion/health.
 */
@ApplicationPath("/")
public class IngestionApplication extends Application {

    @Override
    public Set<Class<?>> getClasses() {
        return Set.of(LogResource.class, StatsResource.class, HealthResource.class);
    }
}
