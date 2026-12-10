package com.loguard.common;

import jakarta.annotation.Resource;
import jakarta.enterprise.concurrent.ManagedScheduledExecutorService;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Runtime "incident" control of a simulated service, used by the demo and the simulator.
 *
 *   POST   /sim/incident?errorRate=0.6&slowRate=0.3&durationSec=60   start an incident
 *   DELETE /sim/incident                                             end it now (back to the baseline)
 *
 * A missing parameter keeps its current value; durationSec defaults to 60. The reset is scheduled on
 * WildFly's ManagedScheduledExecutorService. SIM_INCIDENT_STARTED / SIM_INCIDENT_ENDED are logged so the
 * incidents appear as markers on the Grafana dashboards.
 */
@WebServlet("/sim/incident")
public class ChaosServlet extends HttpServlet {

    private static final int DEFAULT_DURATION_SEC = 60;

    @Inject
    ChaosConfig chaos;

    @Inject
    LogEmitter log;

    @Resource
    ManagedScheduledExecutorService scheduler;

    // guarded by "this": the current incident number and its scheduled reset
    private long incidentId;
    private ScheduledFuture<?> pendingReset;

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        double errorRate;
        double slowRate;
        int durationSec;
        try {
            errorRate = param(request, "errorRate", chaos.getErrorProb());
            slowRate = param(request, "slowRate", chaos.getSlowProb());
            durationSec = (int) param(request, "durationSec", DEFAULT_DURATION_SEC);
        } catch (NumberFormatException e) {
            writeJson(response, 400, error("errorRate, slowRate and durationSec must be numbers"));
            return;
        }
        if (durationSec <= 0) {
            writeJson(response, 400, error("durationSec must be greater than 0"));
            return;
        }

        synchronized (this) {
            cancelPendingReset();
            chaos.incident(errorRate, slowRate);
            long id = ++incidentId;
            pendingReset = scheduler.schedule(() -> endIncident(id), durationSec, TimeUnit.SECONDS);
        }
        log.info("SIM_INCIDENT_STARTED", "errorRate", chaos.getErrorProb(), "slowRate", chaos.getSlowProb(),
                "durationSec", durationSec, "ip", ClientIp.of(request));
        writeJson(response, 200, state("incident", durationSec));
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException {
        synchronized (this) {
            cancelPendingReset();
            endIncident(incidentId);
        }
        writeJson(response, 200, state("baseline", 0));
    }

    /** Back to the baseline, unless a newer incident has started meanwhile. */
    private synchronized void endIncident(long id) {
        if (id != incidentId) {
            return;
        }
        pendingReset = null;
        chaos.reset();
        log.info("SIM_INCIDENT_ENDED", "errorRate", chaos.getErrorProb(), "slowRate", chaos.getSlowProb());
    }

    private void cancelPendingReset() {
        if (pendingReset != null) {
            pendingReset.cancel(false);
            pendingReset = null;
        }
    }

    private static double param(HttpServletRequest request, String name, double defaultValue) {
        String value = request.getParameter(name);
        return value == null || value.isBlank() ? defaultValue : Double.parseDouble(value.trim());
    }

    private String state(String mode, int durationSec) {
        return Json.createObjectBuilder()
                .add("mode", mode)
                .add("errorRate", chaos.getErrorProb())
                .add("slowRate", chaos.getSlowProb())
                .add("durationSec", durationSec)
                .build().toString();
    }

    private static String error(String message) {
        return Json.createObjectBuilder().add("error", "bad_request").add("message", message).build().toString();
    }

    private static void writeJson(HttpServletResponse response, int status, String json) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(json);
    }
}
