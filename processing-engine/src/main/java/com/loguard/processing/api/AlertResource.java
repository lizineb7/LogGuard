package com.loguard.processing.api;

import com.loguard.processing.alert.AlertFilter;
import com.loguard.processing.alert.AlertPage;
import com.loguard.processing.alert.AlertService;
import com.loguard.processing.alert.AlertView;
import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import com.loguard.processing.index.EsClient;
import com.loguard.processing.index.LogQueries;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Alerts (guide 12.2), for ANALYST and ADMIN. The checks are in AlertService (@RolesAllowed).
 *   GET   /api/alerts?status=&severity=&rule=&service=&from=&to=&page=&size=   one page, newest first
 *   GET   /api/alerts/counts?service=                                  {"OPEN": 4, "ACKNOWLEDGED": 1, "RESOLVED": 2, "ALL": 7}
 *   GET   /api/alerts/{id}                                             the alert + relatedLogs from Elasticsearch
 *   PATCH /api/alerts/{id}   {"status": "ACKNOWLEDGED" | "RESOLVED"}   acknowledge or resolve
 */
@Path("/alerts")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class AlertResource {

    private static final Logger LOG = Logger.getLogger(AlertResource.class.getName());
    private static final int RELATED_LOGS = 200;

    /** GET /api/alerts/{id}: relatedLogsError is set (and relatedLogs empty) when Elasticsearch is unreachable. */
    public record AlertDetail(AlertView alert, JsonArray relatedLogs, String relatedLogsError) {
    }

    @Inject
    AlertService alerts;

    @Inject
    EsClient es;

    @GET
    public AlertPage list(@QueryParam("status") String status,
                          @QueryParam("severity") String severity,
                          @QueryParam("rule") String rule,
                          @QueryParam("service") String service,
                          @QueryParam("from") String from,
                          @QueryParam("to") String to,
                          @QueryParam("page") @DefaultValue("0") int page,
                          @QueryParam("size") @DefaultValue("20") int size) {
        AlertFilter filter = new AlertFilter(
                ApiInput.enumOrNull(AlertStatus.class, status, "status"),
                ApiInput.enumOrNull(Severity.class, severity, "severity"),
                ApiInput.enumOrNull(RuleType.class, rule, "rule"),
                ApiInput.instantOrNull(from, "from"),
                ApiInput.instantOrNull(to, "to"),
                ApiInput.blankToNull(service));
        return alerts.list(filter, Math.max(0, page), Math.max(1, Math.min(size, 100)));
    }

    /** Number of alerts per status (and "ALL"), for the status tabs and the nav badge of the UI. */
    @GET
    @Path("/counts")
    public Map<String, Long> counts(@QueryParam("service") String service) {
        return alerts.countByStatus(ApiInput.blankToNull(service));
    }

    @GET
    @Path("/{id}")
    public AlertDetail get(@PathParam("id") long id) {
        AlertView alert = alerts.find(id);
        Instant start = alert.windowStart() != null ? alert.windowStart() : alert.createdAt();
        Instant end = latest(alert.windowEnd(), alert.lastSeen(), start);
        JsonObject query = LogQueries.related(alert.sourceIp(), alert.service(), start, end, RELATED_LOGS);
        try {
            return new AlertDetail(alert, LogQueries.hits(es.search(LogQueries.INDEX, query.toString())), null);
        } catch (IOException e) {
            LOG.warning("Related logs of alert #" + id + " unavailable: " + e.getMessage());
            return new AlertDetail(alert, Json.createArrayBuilder().build(), "Elasticsearch unavailable");
        }
    }

    @PATCH
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public AlertView changeStatus(@PathParam("id") long id, JsonObject body, @Context HttpServletRequest request) {
        ApiInput.requireBody(body);
        AlertStatus target = ApiInput.enumOrNull(AlertStatus.class, ApiInput.optString(body, "status"), "status");
        return alerts.changeStatus(id, target, request.getUserPrincipal().getName());
    }

    private static Instant latest(Instant a, Instant b, Instant fallback) {
        Instant best = fallback;
        if (a != null && a.isAfter(best)) {
            best = a;
        }
        if (b != null && b.isAfter(best)) {
            best = b;
        }
        return best;
    }
}
