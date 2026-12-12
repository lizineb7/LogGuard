package com.loguard.processing.api;

import com.loguard.processing.alert.AlertService;
import com.loguard.processing.entity.Severity;
import com.loguard.processing.index.EsClient;
import com.loguard.processing.index.LogQueries;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Counters of the Overview page (guide 12.2, Student A), for ANALYST and ADMIN.
 *
 *   GET /api/stats/summary ->
 *   {"openAlerts": {"LOW": 0, "MEDIUM": 1, "HIGH": 1, "CRITICAL": 0}, "openAlertsTotal": 2,
 *    "alertsLast24h": 3,                                   (PostgreSQL)
 *    "logsLast24h": 52000, "requestsLast24h": 21000,
 *    "errorsLast24h": 640, "errorRatePercent": 3.05,       (Elasticsearch: HTTP 5xx / HTTP requests)
 *    "elasticsearch": "up", "generatedAt": "..."}
 * If Elasticsearch is down, the log numbers are null and "elasticsearch" is "down"; the alert numbers still come.
 */
@Path("/stats")
@RequestScoped
public class StatsResource {

    private static final Logger LOG = Logger.getLogger(StatsResource.class.getName());

    @Inject
    AlertService alerts;

    @Inject
    EsClient es;

    @GET
    @Path("/summary")
    @Produces(MediaType.APPLICATION_JSON)
    public JsonObject summary() {
        Instant now = Instant.now();
        JsonObjectBuilder out = Json.createObjectBuilder();

        Map<Severity, Long> open = alerts.countOpenBySeverity();
        JsonObjectBuilder bySeverity = Json.createObjectBuilder();
        open.forEach((severity, count) -> bySeverity.add(severity.name(), count));
        out.add("openAlerts", bySeverity)
           .add("openAlertsTotal", open.values().stream().mapToLong(Long::longValue).sum())
           .add("alertsLast24h", alerts.countCreatedSince(now.minus(Duration.ofHours(24))));

        try {
            LogQueries.Summary s = LogQueries.parseSummary(es.search(LogQueries.INDEX, LogQueries.summary().toString()));
            out.add("logsLast24h", s.logs())
               .add("requestsLast24h", s.requests())
               .add("errorsLast24h", s.errors())
               .add("errorRatePercent", s.errorRatePercent())
               .add("elasticsearch", "up");
        } catch (IOException e) {
            LOG.warning("Stats from Elasticsearch unavailable: " + e.getMessage());
            out.addNull("logsLast24h").addNull("requestsLast24h").addNull("errorsLast24h").addNull("errorRatePercent")
               .add("elasticsearch", "down");
        }
        return out.add("generatedAt", now.toString()).build();
    }
}
