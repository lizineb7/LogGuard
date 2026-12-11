package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ErrorBurstDetectorTest {

    private static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    private final ErrorBurstDetector detector = new ErrorBurstDetector();
    private final RuleConfig cfg = new RuleConfig(RuleType.ERROR_BURST, 10, 30, 120, Severity.MEDIUM);
    private WindowStore windows;

    @BeforeEach
    void setUp() {
        windows = new WindowStore();
    }

    private static LogEvent event(String service, String level, Integer status, long secondsAfterT0) {
        LogEvent e = new LogEvent();
        e.setService(service);
        e.setLevel(level);
        e.setEvent(status != null ? "HTTP_REQUEST" : "INTERNAL_ERROR");
        e.setStatus(status);
        e.setPath("/api/orders");
        e.setTimestamp(T0.plusSeconds(secondsAfterT0));
        return e;
    }

    private Optional<AlertCandidate> error(String service, long sec) {
        return detector.evaluate(event(service, "ERROR", null, sec), cfg, windows);
    }

    @Test
    void typeIsErrorBurst() {
        assertEquals(RuleType.ERROR_BURST, detector.type());
    }

    @Test
    void belowThresholdDoesNotFire() {
        for (int i = 0; i < 9; i++) {
            assertTrue(error("api-service", i).isEmpty());
        }
    }

    @Test
    void firesAtThresholdWithServiceAsKey() {
        for (int i = 0; i < 9; i++) {
            error("api-service", i);
        }
        AlertCandidate c = error("api-service", 9).orElseThrow();
        assertEquals(RuleType.ERROR_BURST, c.ruleType());
        assertEquals(Severity.MEDIUM, c.severity());
        assertEquals("api-service", c.key());
        assertEquals("api-service", c.service());
        assertNull(c.sourceIp());
        assertEquals(10, c.eventCount());
        assertEquals(T0, c.windowStart());
        assertEquals(T0.plusSeconds(9), c.windowEnd());
        assertEquals("Error burst on api-service", c.title());
    }

    @Test
    void status5xxCountsEvenWhenLevelIsNotError() {
        for (int i = 0; i < 9; i++) {
            detector.evaluate(event("api-service", "WARN", 503, i), cfg, windows);
        }
        assertTrue(detector.evaluate(event("api-service", "WARN", 500, 9), cfg, windows).isPresent());
    }

    @Test
    void clientErrorsAndInfoAreIgnored() {
        for (int i = 0; i < 20; i++) {
            assertTrue(detector.evaluate(event("api-service", "WARN", 404, i), cfg, windows).isEmpty());
            assertTrue(detector.evaluate(event("api-service", "INFO", 200, i), cfg, windows).isEmpty());
        }
        assertEquals(0, windows.size());
    }

    @Test
    void errorsOutsideTheWindowExpire() {
        for (int i = 0; i < 9; i++) {
            error("api-service", i);           // t = 0..8
        }
        assertTrue(error("api-service", 40).isEmpty());   // 30 s window: the first 9 are gone
    }

    @Test
    void servicesAreCountedSeparately() {
        for (int i = 0; i < 9; i++) {
            error("api-service", i);
            error("auth-service", i);
        }
        assertTrue(error("web-service", 9).isEmpty());
        assertTrue(error("auth-service", 9).isPresent());
    }
}
