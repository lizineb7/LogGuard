package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class SuspiciousLoginDetectorTest {

    private static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    private final SuspiciousLoginDetector detector = new SuspiciousLoginDetector();
    private final RuleConfig cfg = new RuleConfig(RuleType.SUSPICIOUS_LOGIN, 3, 300, 300, Severity.CRITICAL);
    private WindowStore windows;

    @BeforeEach
    void setUp() {
        windows = new WindowStore();
    }

    private Optional<AlertCandidate> login(String event, String ip, long secondsAfterT0) {
        LogEvent e = new LogEvent();
        e.setService("auth-service");
        e.setLevel(event.equals("LOGIN_FAILED") ? "WARN" : "INFO");
        e.setEvent(event);
        e.setIp(ip);
        e.setUser("admin");
        e.setTimestamp(T0.plusSeconds(secondsAfterT0));
        return detector.evaluate(e, cfg, windows);
    }

    @Test
    void typeIsSuspiciousLogin() {
        assertEquals(RuleType.SUSPICIOUS_LOGIN, detector.type());
    }

    @Test
    void failuresAloneNeverFire() {
        for (int i = 0; i < 20; i++) {
            assertTrue(login("LOGIN_FAILED", "198.51.100.23", i).isEmpty());
        }
    }

    @Test
    void successAfterThreeFailuresFires() {
        login("LOGIN_FAILED", "198.51.100.23", 0);
        login("LOGIN_FAILED", "198.51.100.23", 1);
        login("LOGIN_FAILED", "198.51.100.23", 2);
        AlertCandidate c = login("LOGIN_SUCCESS", "198.51.100.23", 3).orElseThrow();
        assertEquals(RuleType.SUSPICIOUS_LOGIN, c.ruleType());
        assertEquals(Severity.CRITICAL, c.severity());
        assertEquals("198.51.100.23", c.key());
        assertEquals("198.51.100.23", c.sourceIp());
        assertEquals("admin", c.username());
        assertEquals(4, c.eventCount());              // 3 failures + the success
        assertEquals(T0, c.windowStart());
        assertEquals(T0.plusSeconds(3), c.windowEnd());
        assertEquals("Suspicious login of admin from 198.51.100.23", c.title());
    }

    @Test
    void successAfterTwoFailuresDoesNotFire() {
        login("LOGIN_FAILED", "198.51.100.23", 0);
        login("LOGIN_FAILED", "198.51.100.23", 1);
        assertTrue(login("LOGIN_SUCCESS", "198.51.100.23", 2).isEmpty());
    }

    @Test
    void normalSuccessfulLoginsDoNotFire() {
        for (int i = 0; i < 50; i++) {
            assertTrue(login("LOGIN_SUCCESS", "10.0.1." + (i % 20 + 1), i).isEmpty());
        }
    }

    @Test
    void failuresOlderThanTheWindowAreForgotten() {
        login("LOGIN_FAILED", "198.51.100.23", 0);
        login("LOGIN_FAILED", "198.51.100.23", 1);
        login("LOGIN_FAILED", "198.51.100.23", 2);
        assertTrue(login("LOGIN_SUCCESS", "198.51.100.23", 400).isEmpty());   // 300 s window
    }

    @Test
    void failuresFromAnotherIpDoNotCount() {
        login("LOGIN_FAILED", "203.0.113.66", 0);
        login("LOGIN_FAILED", "203.0.113.66", 1);
        login("LOGIN_FAILED", "203.0.113.66", 2);
        assertTrue(login("LOGIN_SUCCESS", "198.51.100.23", 3).isEmpty());
    }

    @Test
    void countInWindowDoesNotAddAnEvent() {
        windows.add("k", T0, Duration.ofSeconds(60));
        assertEquals(1, windows.countInWindow("k", T0.plusSeconds(10), Duration.ofSeconds(60)));
        assertEquals(1, windows.countInWindow("k", T0.plusSeconds(10), Duration.ofSeconds(60)));
        assertEquals(0, windows.countInWindow("k", T0.plusSeconds(61), Duration.ofSeconds(60)));
        assertEquals(0, windows.countInWindow("unknown", T0, Duration.ofSeconds(60)));
    }
}
