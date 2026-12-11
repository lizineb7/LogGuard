package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BruteForceDetectorTest {

    private static final Instant T0 = Instant.parse("2026-12-10T10:00:00Z");

    private final BruteForceDetector detector = new BruteForceDetector();
    private final RuleConfig cfg = new RuleConfig(RuleType.BRUTE_FORCE, 5, 60, 120, Severity.HIGH);
    private WindowStore windows;

    @BeforeEach
    void setUp() {
        windows = new WindowStore();
    }

    private LogEvent event(String name, String ip, long secondsAfterT0) {
        LogEvent e = new LogEvent();
        e.setService("auth-service");
        e.setLevel("WARN");
        e.setEvent(name);
        e.setIp(ip);
        e.setUser("admin");
        e.setTimestamp(T0.plusSeconds(secondsAfterT0));
        return e;
    }

    private Optional<AlertCandidate> failed(String ip, long sec) {
        return detector.evaluate(event("LOGIN_FAILED", ip, sec), cfg, windows);
    }

    @Test
    void typeIsBruteForce() {
        assertEquals(RuleType.BRUTE_FORCE, detector.type());
    }

    @Test
    void belowThresholdDoesNotFire() {
        for (int i = 0; i < 4; i++) {
            assertTrue(failed("1.1.1.1", i).isEmpty());
        }
    }

    @Test
    void firesWhenThresholdIsReached() {
        for (int i = 0; i < 4; i++) {
            failed("1.1.1.1", i);
        }
        AlertCandidate c = failed("1.1.1.1", 4).orElseThrow();
        assertEquals(RuleType.BRUTE_FORCE, c.ruleType());
        assertEquals(Severity.HIGH, c.severity());
        assertEquals("1.1.1.1", c.sourceIp());
        assertEquals("admin", c.username());
        assertEquals(5, c.eventCount());
        assertEquals(T0, c.windowStart());
        assertEquals(T0.plusSeconds(4), c.windowEnd());
    }

    @Test
    void keepsFiringWhileAboveThreshold() {
        for (int i = 0; i < 5; i++) {
            failed("1.1.1.1", i);
        }
        assertEquals(6, failed("1.1.1.1", 5).orElseThrow().eventCount());
    }

    @Test
    void failuresOutsideTheWindowDoNotCount() {
        for (int i = 0; i < 4; i++) {
            failed("2.2.2.2", i);
        }
        assertTrue(failed("2.2.2.2", 120).isEmpty());
    }

    @Test
    void differentIpsAreCountedSeparately() {
        for (int i = 0; i < 3; i++) {
            assertTrue(failed("3.3.3.3", i).isEmpty());
            assertTrue(failed("4.4.4.4", i).isEmpty());
        }
    }

    @Test
    void otherEventsAndMissingIpAreIgnored() {
        for (int i = 0; i < 10; i++) {
            assertTrue(detector.evaluate(event("LOGIN_SUCCESS", "5.5.5.5", i), cfg, windows).isEmpty());
            assertTrue(detector.evaluate(event("LOGIN_FAILED", null, i), cfg, windows).isEmpty());
        }
    }

    @Test
    void usesTheConfiguredThreshold() {
        RuleConfig low = new RuleConfig(RuleType.BRUTE_FORCE, 3, 60, 120, Severity.HIGH);
        detector.evaluate(event("LOGIN_FAILED", "6.6.6.6", 0), low, windows);
        detector.evaluate(event("LOGIN_FAILED", "6.6.6.6", 1), low, windows);
        assertTrue(detector.evaluate(event("LOGIN_FAILED", "6.6.6.6", 2), low, windows).isPresent());
    }
}