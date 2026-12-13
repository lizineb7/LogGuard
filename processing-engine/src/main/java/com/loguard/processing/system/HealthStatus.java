package com.loguard.processing.system;

/** The rules that turn measurements into UP / DEGRADED / DOWN (pure functions, unit tested). */
public final class HealthStatus {

    public static final String UP = "UP";
    public static final String DEGRADED = "DEGRADED";
    public static final String DOWN = "DOWN";

    private HealthStatus() {
    }

    /**
     * One simulated service.
     * DOWN: GET /health did not answer. DEGRADED: it answers, but its average latencyMs over the last 5 minutes
     * reached the LATENCY_SPIKE threshold (the same limit as the rule). UP otherwise.
     */
    public static String service(Long probeMs, Long avgLatencyMs, int latencyThresholdMs) {
        if (probeMs == null) {
            return DOWN;
        }
        if (avgLatencyMs != null && avgLatencyMs >= latencyThresholdMs) {
            return DEGRADED;
        }
        return UP;
    }

    /** The whole platform: UP only if the database, Elasticsearch and every service are UP. */
    public static String overall(boolean databaseUp, boolean elasticsearchUp, Iterable<String> serviceStatuses) {
        if (!databaseUp) {
            return DOWN;
        }
        boolean allUp = elasticsearchUp;
        for (String s : serviceStatuses) {
            allUp &= UP.equals(s);
        }
        return allUp ? UP : DEGRADED;
    }
}
