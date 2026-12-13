package com.loguard.processing.api;

import com.loguard.common.Env;
import com.loguard.processing.index.EsClient;
import com.loguard.processing.index.IndexBuffer;
import com.loguard.processing.index.LogQueries;
import com.loguard.processing.rules.RuleService;
import com.loguard.processing.rules.RuleService.RuleView;
import com.loguard.processing.system.DevTools;
import com.loguard.processing.system.HealthStatus;
import com.loguard.processing.system.MonitoredServices;
import com.loguard.processing.system.ServiceProbe;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Platform health (guide 12.2, Student B), for ANALYST and ADMIN; plus the demo "Simulate attack" (ADMIN).
 *
 *   GET /api/system/health ->
 *   {"status": "UP" | "DEGRADED" | "DOWN",
 *    "services": [{"name": "auth-service", "transport": "UDP", "status": "UP", "probeMs": 4,
 *                  "avgLatencyMs": 48, "logsLast5m": 310, "lastLog": "..."}, ...],
 *    "servicesUp": 3, "servicesTotal": 3,
 *    "database": "up", "elasticsearch": "up",
 *    "indexBuffer": {"buffered": 0, "indexed": 52000, "dropped": 0, ...},
 *    "notifyEmail": "soc@loguard.local", "devTools": true, "generatedAt": "..."}
 *
 *   POST /api/system/simulate-attack?scenario=BRUTE_FORCE  (ADMIN, only with LOGUARD_DEV_TOOLS=true)
 *        scenario = BRUTE_FORCE (default), CREDENTIAL_STUFFING, ACCOUNT_COMPROMISE, ERROR_BURST or LATENCY_SPIKE
 *        -> {"scenario", "rule", "ip", "requests", "summary"}
 */
@Path("/system")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class SystemResource {

    private static final Logger LOG = Logger.getLogger(SystemResource.class.getName());
    private static final int DEFAULT_LATENCY_THRESHOLD_MS = 1000;

    @Inject
    ServiceProbe probe;

    @Inject
    EsClient es;

    @Inject
    IndexBuffer buffer;

    @Inject
    RuleService rules;

    @Inject
    DevTools devTools;

    @GET
    @Path("/health")
    public JsonObject health() {
        // PostgreSQL: reading the rules proves the database answers, and gives the LATENCY_SPIKE threshold
        boolean databaseUp = true;
        int latencyThreshold = DEFAULT_LATENCY_THRESHOLD_MS;
        try {
            for (RuleView r : rules.list()) {
                if ("LATENCY_SPIKE".equals(r.type())) {
                    latencyThreshold = r.threshold();
                }
            }
        } catch (RuntimeException e) {
            LOG.warning("Health: database unavailable: " + e.getMessage());
            databaseUp = false;
        }

        // Elasticsearch: logs and average latency of each service over the last 5 minutes
        boolean esUp = true;
        Map<String, LogQueries.ServiceActivity> activity = Map.of();
        try {
            activity = LogQueries.parseServiceActivity(es.search(LogQueries.INDEX, LogQueries.serviceActivity().toString()));
        } catch (IOException e) {
            esUp = false;
        }

        Map<String, Long> probes = probe.probeAll();
        JsonArrayBuilder services = Json.createArrayBuilder();
        List<String> statuses = new ArrayList<>();
        int up = 0;
        for (MonitoredServices.Service s : probe.services()) {
            Long probeMs = probes.get(s.name());
            LogQueries.ServiceActivity a = activity.get(s.name());
            Long avgLatency = a == null ? null : a.avgLatencyMs();
            String status = HealthStatus.service(probeMs, avgLatency, latencyThreshold);
            statuses.add(status);
            if (!HealthStatus.DOWN.equals(status)) {
                up++;
            }
            JsonObjectBuilder row = Json.createObjectBuilder()
                    .add("name", s.name())
                    .add("transport", s.transport())
                    .add("status", status)
                    .add("logsLast5m", a == null ? 0 : a.logs());
            addNullable(row, "probeMs", probeMs);
            addNullable(row, "avgLatencyMs", avgLatency);
            if (a != null && a.lastLog() != null) {
                row.add("lastLog", a.lastLog().toString());
            } else {
                row.addNull("lastLog");
            }
            services.add(row);
        }

        JsonObjectBuilder bufferStats = Json.createObjectBuilder();
        buffer.stats().forEach((k, v) -> {
            if (v instanceof Number n) {
                bufferStats.add(k, n.longValue());
            } else if (v instanceof Boolean b) {
                bufferStats.add(k, b);
            } else {
                bufferStats.add(k, String.valueOf(v));
            }
        });

        return Json.createObjectBuilder()
                .add("status", HealthStatus.overall(databaseUp, esUp, statuses))
                .add("services", services)
                .add("servicesUp", up)
                .add("servicesTotal", probe.services().size())
                .add("database", databaseUp ? "up" : "down")
                .add("elasticsearch", esUp ? "up" : "down")
                .add("indexBuffer", bufferStats)
                .add("latencyThresholdMs", latencyThreshold)
                .add("notifyEmail", Env.get("ALERT_EMAIL_TO", "soc@loguard.local"))
                .add("devTools", DevTools.isEnabled())
                .add("generatedAt", Instant.now().toString())
                .build();
    }

    @POST
    @Path("/simulate-attack")
    public DevTools.Simulation simulateAttack(@QueryParam("scenario") String scenario, @Context HttpServletRequest request) {
        return devTools.run(scenario, request.getUserPrincipal().getName());
    }

    private static void addNullable(JsonObjectBuilder b, String name, Long value) {
        if (value == null) {
            b.addNull(name);
        } else {
            b.add(name, value);
        }
    }
}
