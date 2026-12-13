package com.loguard.processing.live;

import com.loguard.processing.alert.AlertRaised;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;

import java.time.Instant;
import java.util.logging.Logger;

/**
 * Pushes every NEW alert to the open WebSocket connections (Student B).
 *
 * Like EmailNotifier, it observes the CDI event AlertRaised, which RuleEngine fires asynchronously after the alert
 * was committed. So the UI never shows an alert that was rolled back, and a slow browser never slows the engine.
 */
@ApplicationScoped
public class AlertBroadcaster {

    private static final Logger LOG = Logger.getLogger(AlertBroadcaster.class.getName());

    void onAlert(@ObservesAsync AlertRaised alert) {
        int sent = AlertWebSocket.broadcast(message(alert).toString());
        LOG.info(() -> "Alert #" + alert.alertId() + " pushed to " + sent + " live UI connection(s)");
    }

    /** {"type": "ALERT_CREATED", "alert": {...}}: the same field names as GET /api/alerts/{id}. */
    static JsonObject message(AlertRaised a) {
        JsonObjectBuilder alert = Json.createObjectBuilder()
                .add("id", a.alertId())
                .add("rule", a.ruleType().name())
                .add("severity", a.severity().name())
                .add("status", "OPEN")
                .add("eventCount", a.eventCount());
        add(alert, "title", a.title());
        add(alert, "details", a.details());
        add(alert, "sourceIp", a.sourceIp());
        add(alert, "username", a.username());
        add(alert, "service", a.service());
        add(alert, "windowStart", a.windowStart());
        add(alert, "windowEnd", a.windowEnd());
        add(alert, "createdAt", a.createdAt());
        return Json.createObjectBuilder()
                .add("type", "ALERT_CREATED")
                .add("alert", alert)
                .build();
    }

    private static void add(JsonObjectBuilder b, String name, Object value) {
        if (value == null) {
            b.addNull(name);
        } else if (value instanceof Instant instant) {
            b.add(name, instant.toString());
        } else {
            b.add(name, value.toString());
        }
    }
}
