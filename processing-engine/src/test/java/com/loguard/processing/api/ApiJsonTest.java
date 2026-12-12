package com.loguard.processing.api;

import com.loguard.processing.alert.AlertPage;
import com.loguard.processing.alert.AlertView;
import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What the REST API really sends: the records are turned into JSON by JSON-B (Yasson, as in WildFly),
 * and the request bodies are read by ApiInput.
 */
class ApiJsonTest {

    private static final Jsonb JSONB = JsonbBuilder.create();
    private static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    private static JsonObject toJson(Object value) {
        return Json.createReader(new StringReader(JSONB.toJson(value))).readObject();
    }

    private static AlertView alert() {
        return new AlertView(12, RuleType.BRUTE_FORCE, "Brute force login", Severity.HIGH, AlertStatus.OPEN,
                "Brute force from 203.0.113.66", "40 failed logins", "203.0.113.66", "admin", "auth-service",
                40, T0, T0.plusSeconds(8), T0.plusSeconds(4), T0.plusSeconds(8), null, null, null);
    }

    @Test
    void alertPageBecomesTheExpectedJson() {
        JsonObject json = toJson(new AlertPage(List.of(alert()), 0, 20, 1));
        assertEquals(1, json.getInt("total"));
        JsonObject a = json.getJsonArray("items").getJsonObject(0);
        assertEquals(12, a.getInt("id"));
        assertEquals("BRUTE_FORCE", a.getString("rule"));
        assertEquals("HIGH", a.getString("severity"));
        assertEquals("OPEN", a.getString("status"));
        assertEquals(40, a.getInt("eventCount"));
        assertEquals("2026-12-11T10:00:00Z", a.getString("windowStart"));
    }

    @Test
    void alertDetailCarriesTheRelatedLogsArray() {
        var logs = Json.createArrayBuilder().add(Json.createObjectBuilder().add("event", "LOGIN_FAILED")).build();
        JsonObject json = toJson(new AlertResource.AlertDetail(alert(), logs, null));
        assertEquals("LOGIN_FAILED", json.getJsonArray("relatedLogs").getJsonObject(0).getString("event"));
        assertEquals("203.0.113.66", json.getJsonObject("alert").getString("sourceIp"));
    }

    @Test
    void meHasUsernameAndRole() {
        JsonObject json = toJson(new AuthResource.Me("analyst", "ANALYST"));
        assertEquals("analyst", json.getString("username"));
        assertEquals("ANALYST", json.getString("role"));
    }

    @Test
    void bodyFieldsAreReadAndChecked() {
        JsonObject body = Json.createObjectBuilder()
                .add("threshold", 8).add("enabled", false).add("severity", "critical").add("bad", "x").build();
        assertEquals(8, ApiInput.optInt(body, "threshold"));
        assertEquals(false, ApiInput.optBoolean(body, "enabled"));
        assertNull(ApiInput.optInt(body, "windowSeconds"));
        assertEquals(Severity.CRITICAL, ApiInput.enumOrNull(Severity.class, ApiInput.optString(body, "severity"), "severity"));
        assertThrows(ApiException.class, () -> ApiInput.optInt(body, "bad"));
        assertThrows(ApiException.class, () -> ApiInput.requiredString(body, "username"));
    }

    @Test
    void queryParametersAreChecked() {
        assertNull(ApiInput.enumOrNull(AlertStatus.class, "", "status"));
        assertEquals(AlertStatus.OPEN, ApiInput.enumOrNull(AlertStatus.class, "open", "status"));
        assertThrows(ApiException.class, () -> ApiInput.enumOrNull(AlertStatus.class, "CLOSED", "status"));
        assertEquals(T0, ApiInput.instantOrNull("2026-12-11T10:00:00Z", "from"));
        ApiException e = assertThrows(ApiException.class, () -> ApiInput.instantOrNull("yesterday", "from"));
        assertEquals(400, e.getStatus());
    }
}
