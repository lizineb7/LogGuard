package com.loguard.common;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class LogParserTest {

    private static final String VALID =
            "ts=2026-11-28T23:50:01.123Z service=auth-service level=WARN event=LOGIN_FAILED "
            + "user=admin ip=203.0.113.66 latencyMs=48 reason=bad_password";

    private final LogParser parser = new LogParser();

    // 1. a valid line
    @Test
    void validLine() {
        LogEvent e = parser.parse(VALID).orElseThrow();
        assertEquals(Instant.parse("2026-11-28T23:50:01.123Z"), e.getTimestamp());
        assertEquals("auth-service", e.getService());
        assertEquals("WARN", e.getLevel());
        assertEquals("LOGIN_FAILED", e.getEvent());
        assertEquals("admin", e.getUser());
        assertEquals("203.0.113.66", e.getIp());
        assertEquals(48L, e.getLatencyMs());
        assertEquals("bad_password", e.getReason());
        assertEquals(VALID, e.getRaw());
        assertTrue(e.getExtra().isEmpty());
    }

    // 2. a <PRI> prefix
    @Test
    void priPrefixIsIgnored() {
        LogEvent e = parser.parse("<132>" + VALID).orElseThrow();
        assertEquals("auth-service", e.getService());
        assertEquals("LOGIN_FAILED", e.getEvent());
        assertTrue(e.getRaw().startsWith("<132>"));
    }

    // 3. quoted values
    @Test
    void quotedValues() {
        String line = "service=web-service level=INFO event=HTTP_REQUEST method=GET "
                + "path=\"/my page\" status=404 reason=\"not found\"";
        LogEvent e = parser.parse(line).orElseThrow();
        assertEquals("/my page", e.getPath());
        assertEquals("not found", e.getReason());
        assertEquals(404, e.getStatus());
    }

    // 4. a missing service (and a missing level)
    @Test
    void missingServiceOrLevelGivesEmpty() {
        assertTrue(parser.parse("ts=2026-11-28T23:50:01Z level=WARN event=X").isEmpty());
        assertTrue(parser.parse("ts=2026-11-28T23:50:01Z service=a event=X").isEmpty());
    }

    // 5. garbage input never throws
    @Test
    void garbageInputNeverThrows() {
        String[] garbage = {null, "", "   ", "hello world", "@@@ === !!!", "<<<>>>", "\u0000\u0001"};
        for (String g : garbage) {
            Optional<LogEvent> result = assertDoesNotThrow(() -> parser.parse(g));
            assertTrue(result.isEmpty(), "should be empty for: " + g);
        }
    }

    // 6. a missing ts: the arrival time is used
    @Test
    void missingTsUsesArrivalTime() {
        Instant before = Instant.now();
        LogEvent e = parser.parse("service=a level=ERROR event=Z").orElseThrow();
        Instant after = Instant.now();
        assertNotNull(e.getTimestamp());
        assertFalse(e.getTimestamp().isBefore(before));
        assertFalse(e.getTimestamp().isAfter(after));
    }

    // bonus: unknown keys, typed numbers, lower-case level, default event
    @Test
    void unknownKeysGoToExtraAndLevelIsNormalized() {
        LogEvent e = parser.parse("service=api-service level=info orderId=17 latencyMs=abc").orElseThrow();
        assertEquals("INFO", e.getLevel());
        assertEquals("UNKNOWN", e.getEvent());
        assertEquals("17", e.getExtra().get("orderId"));
        assertEquals("abc", e.getExtra().get("latencyMs"));
        assertNull(e.getLatencyMs());
    }

    // bonus: very long input is cut at 4096 characters
    @Test
    void veryLongInputIsTruncated() {
        String line = "service=a level=INFO event=E msg=" + "x".repeat(10000);
        LogEvent e = parser.parse(line).orElseThrow();
        assertEquals(4096, e.getRaw().length());
    }
}