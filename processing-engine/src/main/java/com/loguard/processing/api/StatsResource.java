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
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Numbers and charts of the Overview page (guide 12.2, Student A), for ANALYST and ADMIN.
 * service (optional, e.g. auth-service) = the UI's global service filter; absent = all services.
 *
 *   GET /api/stats/summary?service= ->
 *   {"openAlerts": {"LOW": 0, "MEDIUM": 1, "HIGH": 1, "CRITICAL": 0}, "openAlertsTotal": 2,
 *    "alertsLast24h": 3,                                   (PostgreSQL)
 *    "logsLast24h": 52000, "requestsLast24h": 21000,
 *    "errorsLast24h": 640, "errorRatePercent": 3.05,       (Elasticsearch: HTTP 5xx / HTTP requests)
 *    "elasticsearch": "up", "generatedAt": "..."}
 * If Elasticsearch is down, the log numbers are null and "elasticsearch" is "down"; the alert numbers still come.
 *
 *   GET /api/stats/timeseries?service=&minutes=60 ->
 *   {"from", "to", "intervalSeconds", "points": [{t, requests, errors, errorRatePercent, p95LatencyMs, loginFailed}],
 *    "incidents": [{ts, service}], "topAttacker": {ip, count}}       (503 if Elasticsearch is down)
 */
@Path("/stats")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class StatsResource {

    private static final Logger LOG = Logger.getLogger(StatsResource.class.getName());

    @Inject
    AlertService alerts;

    @Inject
    EsClient es;

    @GET
    @Path("/summary")
    public JsonObject summary(@QueryParam("service") String serviceParam) {
        String service = ApiInput.blankToNull(serviceParam);
        Instant now = Instant.now();
        JsonObjectBuilder out = Json.createObjectBuilder();

        Map<Severity, Long> open = alerts.countOpenBySeverity(service);
        JsonObjectBuilder bySeverity = Json.createObjectBuilder();
        open.forEach((severity, count) -> bySeverity.add(severity.name(), count));
        out.add("openAlerts", bySeverity)
           .add("openAlertsTotal", open.values().stream().mapToLong(Long::longValue).sum())
           .add("alertsLast24h", alerts.countCreatedSince(now.minus(Duration.ofHours(24)), service));

        try {
            LogQueries.Summary s = LogQueries.parseSummary(es.search(LogQueries.INDEX, LogQueries.summary(service).toString()));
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

    /** The two Overview charts: about 60 points over the last {@code minutes} (15 to 1440, default 60). */
    @GET
    @Path("/timeseries")
    public JsonObject timeseries(@QueryParam("service") String service,
                                 @QueryParam("minutes") @DefaultValue("60") int minutes) {
        int span = Math.max(15, Math.min(minutes, 1440));
        int intervalSeconds = Math.max(60, span);   // span minutes * 60 s / 60 points
        Instant to = Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(1));
        Instant from = to.minus(Duration.ofMinutes(span));
        JsonObject query = LogQueries.timeseries(ApiInput.blankToNull(service), from, to, intervalSeconds);
        try {
            JsonObject series = LogQueries.parseTimeseries(es.search(LogQueries.INDEX, query.toString()), intervalSeconds);
            return Json.createObjectBuilder(series)
                    .add("from", from.toString())
                    .add("to", to.toString())
                    .build();
        } catch (IOException e) {
            LOG.warning("Time series from Elasticsearch unavailable: " + e.getMessage());
            throw new ApiException(503, "search_unavailable", "Elasticsearch is not reachable");
        }
    }
}
