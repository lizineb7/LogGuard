package com.loguard.processing.live;

import com.loguard.processing.alert.AlertRaised;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import jakarta.json.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertBroadcasterTest {

    @Test
    void messageHasTheTypeAndTheFieldsOfTheRestApi() {
        Instant t = Instant.parse("2026-12-12T16:14:02Z");
        AlertRaised raised = new AlertRaised(13, RuleType.BRUTE_FORCE, Severity.HIGH, "Brute force from 192.0.2.44",
                "12 failed logins in 60 s", "192.0.2.44", "root", "auth-service", 12, t.minusSeconds(4), t, t);
        JsonObject message = AlertBroadcaster.message(raised);
        assertEquals("ALERT_CREATED", message.getString("type"));
        JsonObject alert = message.getJsonObject("alert");
        assertEquals(13, alert.getInt("id"));
        assertEquals("BRUTE_FORCE", alert.getString("rule"));
        assertEquals("HIGH", alert.getString("severity"));
        assertEquals("OPEN", alert.getString("status"));
        assertEquals("192.0.2.44", alert.getString("sourceIp"));
        assertEquals(12, alert.getInt("eventCount"));
        assertEquals("2026-12-12T16:14:02Z", alert.getString("createdAt"));
    }

    @Test
    void missingValuesBecomeJsonNull() {
        Instant t = Instant.parse("2026-12-12T16:14:02Z");
        AlertRaised raised = new AlertRaised(9, RuleType.ERROR_BURST, Severity.MEDIUM, "Error burst on api-service",
                "27 errors in 30 s", null, null, "api-service", 27, t, t, t);
        assertTrue(AlertBroadcaster.message(raised).getJsonObject("alert").isNull("sourceIp"));
    }
}
