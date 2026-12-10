package com.loguard.common;

import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The shared contract of section 6, tested end to end inside common:
 *   LogEmitter (Student A) writes a line  ->  LogParser (Student B) reads it back,
 *   and a LogEvent survives the JSON-B round trip used on the JMS queue.
 * If one side changes the format, this test fails before anything is deployed.
 */
class ContractTest {

    private static final Instant TS = Instant.parse("2026-11-28T23:50:01.123Z");
    private final LogParser parser = new LogParser();

    @Test
    void emitterLineIsReadBackByTheParser() {
        String line = "<" + LogEmitter.priority("WARN") + ">" + LogEmitter.format(TS, "auth-service", "WARN",
                "LOGIN_FAILED", "user", "admin", "ip", "203.0.113.66", "latencyMs", 48L, "reason", "bad_password");

        LogEvent e = parser.parse(line).orElseThrow();
        assertEquals(TS, e.getTimestamp());
        assertEquals("auth-service", e.getService());
        assertEquals("WARN", e.getLevel());
        assertEquals("LOGIN_FAILED", e.getEvent());
        assertEquals("admin", e.getUser());
        assertEquals("203.0.113.66", e.getIp());
        assertEquals(48L, e.getLatencyMs());
        assertEquals("bad_password", e.getReason());
    }

    @Test
    void httpRequestLineWithQuotedPathAndExtraFields() {
        String line = LogEmitter.format(TS, "api-service", "INFO", "HTTP_REQUEST",
                "method", "POST", "path", "/api/orders x", "status", 201, "ip", "10.0.1.7", "latencyMs", 12L,
                "orderId", 17L, "amount", "59.90");

        LogEvent e = parser.parse(line).orElseThrow();
        assertEquals("POST", e.getMethod());
        assertEquals("/api/orders x", e.getPath());
        assertEquals(201, e.getStatus());
        assertEquals("17", e.getExtra().get("orderId"));
        assertEquals("59.90", e.getExtra().get("amount"));
    }

    @Test
    void logEventSurvivesTheJsonRoundTripOfTheQueue() throws Exception {
        LogEvent original = parser.parse(LogEmitter.format(TS, "api-service", "ERROR", "INTERNAL_ERROR",
                "path", "/api/orders", "ip", "10.0.1.7", "orderId", 17L)).orElseThrow();

        try (Jsonb jsonb = JsonbBuilder.create()) {
            String json = jsonb.toJson(original);
            assertFalse(json.contains("\"timestamp\""), "the timestamp must be sent as \"ts\": " + json);

            LogEvent copy = jsonb.fromJson(json, LogEvent.class);
            assertEquals(TS, copy.getTimestamp());
            assertEquals("api-service", copy.getService());
            assertEquals("ERROR", copy.getLevel());
            assertEquals("INTERNAL_ERROR", copy.getEvent());
            assertEquals("/api/orders", copy.getPath());
            assertEquals("17", copy.getExtra().get("orderId"));
            assertEquals(original.getRaw(), copy.getRaw());
        }
    }
}
