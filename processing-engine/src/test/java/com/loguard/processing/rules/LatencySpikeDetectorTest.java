package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class LatencySpikeDetectorTest {

    private static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    private final LatencySpikeDetector detector = new LatencySpikeDetector();
    private final RuleConfig cfg = new RuleConfig(RuleType.LATENCY_SPIKE, 1000, 60, 180, Severity.MEDIUM);
    private WindowStore windows;

    @BeforeEach
    void setUp() {
        windows = new WindowStore();
    }

    private Optional<AlertCandidate> request(String service, long latencyMs, long secondsAfterT0) {
        return detector.evaluate(event("HTTP_REQUEST", service, latencyMs, secondsAfterT0), cfg, windows);
    }

    private static LogEvent event(String name, String service, Long latencyMs, long secondsAfterT0) {
        LogEvent e = new LogEvent();
        e.setService(service);
        e.setLevel("INFO");
        e.setEvent(name);
        e.setLatencyMs(latencyMs);
        e.setTimestamp(T0.plusSeconds(secondsAfterT0));
        return e;
    }

    @Test
    void typeIsLatencySpike() {
        assertEquals(RuleType.LATENCY_SPIKE, detector.type());
    }

    @Test
    void needsAtLeastTenSamples() {
        for (int i = 0; i < 9; i++) {
            assertTrue(request("auth-service", 5000, i).isEmpty(), "only " + (i + 1) + " samples");
        }
        assertTrue(request("auth-service", 5000, 9).isPresent());
    }

    @Test
    void normalTrafficDoesNotFire() {
        // baseline: mostly fast, one slow request in ten
        for (int i = 0; i < 50; i++) {
            long latency = i % 10 == 0 ? 1550 : 60;
            assertTrue(request("auth-service", latency, i).isEmpty());
        }
    }

    @Test
    void firesWhenAverageReachesThreshold() {
        for (int i = 0; i < 9; i++) {
            request("api-service", 1250, i);
        }
        AlertCandidate c = request("api-service", 1250, 9).orElseThrow();
        assertEquals("api-service", c.key());
        assertEquals("api-service", c.service());
        assertEquals(10, c.eventCount());
        assertEquals(T0, c.windowStart());
        assertTrue(c.title().contains("1250 ms"), c.title());
        assertTrue(c.details().contains("over 10 requests"), c.details());
    }

    @Test
    void onlyHttpRequestEventsWithLatencyCount() {
        for (int i = 0; i < 20; i++) {
            assertTrue(detector.evaluate(event("LOGIN_SUCCESS", "auth-service", 5000L, i), cfg, windows).isEmpty());
            assertTrue(detector.evaluate(event("HTTP_REQUEST", "auth-service", null, i), cfg, windows).isEmpty());
        }
        assertEquals(0, windows.size());
    }

    @Test
    void oldSlowRequestsLeaveTheWindow() {
        for (int i = 0; i < 10; i++) {
            request("api-service", 3000, i);            // slow burst at t = 0..9
        }
        for (int i = 0; i < 9; i++) {
            request("api-service", 50, 100 + i);        // 100 s later: the slow ones are out of the 60 s window
        }
        assertTrue(request("api-service", 50, 109).isEmpty());
    }
}
