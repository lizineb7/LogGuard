package com.loguard.ingestion;

import com.loguard.common.LogEvent;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How POST /ingestion/logs turns one JSON object into a LogEvent. */
class LogResourceTest {

    @Test
    void completeMessageIsParsedAsSent() {
        String message = "ts=2026-11-28T23:50:01.123Z service=api-service level=INFO event=ORDER_CREATED orderId=17";
        JsonObject item = Json.createObjectBuilder()
                .add("ts", "2026-11-28T23:50:01.123Z").add("service", "api-service").add("level", "INFO")
                .add("message", message).build();

        LogEvent e = LogResource.toEvent(item).orElseThrow();
        assertEquals("ORDER_CREATED", e.getEvent());
        assertEquals("17", e.getExtra().get("orderId"));
        assertEquals(message, e.getRaw());   // raw keeps exactly what the service sent
    }

    @Test
    void jsonFieldsFillWhatTheMessageLacks() {
        JsonObject item = Json.createObjectBuilder()
                .add("ts", "2026-12-10T10:00:00Z").add("service", "test").add("level", "warn")
                .add("message", "event=LOGIN_FAILED user=admin ip=203.0.113.66").build();

        LogEvent e = LogResource.toEvent(item).orElseThrow();
        assertEquals("test", e.getService());
        assertEquals("WARN", e.getLevel());
        assertEquals(Instant.parse("2026-12-10T10:00:00Z"), e.getTimestamp());
        assertEquals("LOGIN_FAILED", e.getEvent());
        assertEquals("203.0.113.66", e.getIp());
    }

    @Test
    void messageValuesWinOverJsonFields() {
        JsonObject item = Json.createObjectBuilder()
                .add("service", "from-json").add("level", "INFO")
                .add("message", "level=ERROR event=INTERNAL_ERROR").build();

        LogEvent e = LogResource.toEvent(item).orElseThrow();
        assertEquals("from-json", e.getService());
        assertEquals("ERROR", e.getLevel());
    }

    @Test
    void invalidLevelIsRejected() {
        JsonObject item = Json.createObjectBuilder()
                .add("service", "x").add("level", "LOUD").add("message", "event=E").build();
        assertTrue(LogResource.toEvent(item).isEmpty());
    }
}
