package com.loguard.common;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LogEmitterFormatTest {

    private static final Instant TS = Instant.parse("2026-11-28T23:50:01.123Z");

    @Test
    void formatsTheContractLine() {
        String line = LogEmitter.format(TS, "auth-service", "WARN", "LOGIN_FAILED",
                "user", "admin", "ip", "203.0.113.66", "latencyMs", 48L, "reason", "bad_password");
        assertEquals("ts=2026-11-28T23:50:01.123Z service=auth-service level=WARN event=LOGIN_FAILED"
                + " user=admin ip=203.0.113.66 latencyMs=48 reason=bad_password", line);
    }

    @Test
    void quotesValuesWithSpacesAndSkipsNulls() {
        String line = LogEmitter.format(TS, "web-service", "INFO", "HTTP_REQUEST",
                "path", "/search q", "user", null, "status", 200);
        assertEquals("ts=2026-11-28T23:50:01.123Z service=web-service level=INFO event=HTTP_REQUEST"
                + " path=\"/search q\" status=200", line);
    }

    @Test
    void quoteNeutralisesQuotesAndNewlines() {
        assertEquals("\"a 'b' c\"", LogEmitter.quote("a \"b\" c"));
        assertEquals("\"line1 line2\"", LogEmitter.quote("line1\nline2"));
        assertEquals("\"\"", LogEmitter.quote(""));
        assertEquals("plain", LogEmitter.quote("plain"));
    }

    @Test
    void syslogPriorityForLocal0() {
        assertEquals(134, LogEmitter.priority("INFO"));
        assertEquals(132, LogEmitter.priority("WARN"));
        assertEquals(131, LogEmitter.priority("ERROR"));
    }
}
