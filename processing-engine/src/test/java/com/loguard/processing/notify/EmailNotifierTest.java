package com.loguard.processing.notify;

import com.loguard.processing.alert.AlertRaised;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmailNotifierTest {

    private static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    private static AlertRaised bruteForce() {
        return new AlertRaised(12, RuleType.BRUTE_FORCE, Severity.HIGH, "Brute force from 203.0.113.66",
                "5 failed logins from 203.0.113.66 within 60 s", "203.0.113.66", "admin", "auth-service",
                5, T0, T0.plusSeconds(4), T0.plusSeconds(4));
    }

    @Test
    void subjectFollowsTheGuide() {
        assertEquals("[LogGuard][HIGH] Brute force from 203.0.113.66", EmailNotifier.subject(bruteForce()));
    }

    @Test
    void bodyHasTheFactsAndTheLink() {
        String body = EmailNotifier.body(bruteForce(), "http://localhost:8080");
        assertTrue(body.contains("Rule:      BRUTE_FORCE"));
        assertTrue(body.contains("Severity:  HIGH"));
        assertTrue(body.contains("Source IP: 203.0.113.66"));
        assertTrue(body.contains("Events:    5"));
        assertTrue(body.contains("http://localhost:8080/alert.html?id=12"));
    }

    @Test
    void serviceAlertHasNoIpLine() {
        AlertRaised burst = new AlertRaised(13, RuleType.ERROR_BURST, Severity.MEDIUM, "Error burst on api-service",
                "10 errors", null, null, "api-service", 10, T0, T0.plusSeconds(9), T0.plusSeconds(9));
        String body = EmailNotifier.body(burst, "http://localhost:8080");
        assertFalse(body.contains("Source IP"));
        assertTrue(body.contains("Service:   api-service"));
    }
}
