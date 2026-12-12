package com.loguard.processing.api;

import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/** Reads query parameters and JSON bodies; any invalid value becomes a 400 with a clear message. */
public final class ApiInput {

    private ApiInput() {
    }

    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** "high" or "HIGH" -> Severity.HIGH; null/blank -> null; anything else -> 400. */
    public static <E extends Enum<E>> E enumOrNull(Class<E> type, String value, String name) {
        String v = blankToNull(value);
        if (v == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, v.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Invalid " + name + " '" + v + "'");
        }
    }

    /** ISO-8601 instant such as 2026-12-11T10:00:00Z; null/blank -> null. */
    public static Instant instantOrNull(String value, String name) {
        String v = blankToNull(value);
        if (v == null) {
            return null;
        }
        try {
            return Instant.parse(v);
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("Invalid " + name + " '" + v + "', expected e.g. 2026-12-11T10:00:00Z");
        }
    }

    public static JsonObject requireBody(JsonObject body) {
        if (body == null) {
            throw ApiException.badRequest("A JSON body is required");
        }
        return body;
    }

    public static String requiredString(JsonObject body, String field) {
        String value = optString(body, field);
        if (value == null || value.isBlank()) {
            throw ApiException.badRequest("Field '" + field + "' is required");
        }
        return value;
    }

    public static String optString(JsonObject body, String field) {
        JsonValue v = body.get(field);
        if (v == null || v.getValueType() == JsonValue.ValueType.NULL) {
            return null;
        }
        if (v.getValueType() != JsonValue.ValueType.STRING) {
            throw ApiException.badRequest("Field '" + field + "' must be a string");
        }
        return body.getString(field);
    }

    public static Integer optInt(JsonObject body, String field) {
        JsonValue v = body.get(field);
        if (v == null || v.getValueType() == JsonValue.ValueType.NULL) {
            return null;
        }
        if (v.getValueType() != JsonValue.ValueType.NUMBER || !((JsonNumber) v).isIntegral()) {
            throw ApiException.badRequest("Field '" + field + "' must be a whole number");
        }
        return ((JsonNumber) v).intValueExact();
    }

    public static Boolean optBoolean(JsonObject body, String field) {
        JsonValue v = body.get(field);
        if (v == null || v.getValueType() == JsonValue.ValueType.NULL) {
            return null;
        }
        if (v == JsonValue.TRUE) {
            return true;
        }
        if (v == JsonValue.FALSE) {
            return false;
        }
        throw ApiException.badRequest("Field '" + field + "' must be true or false");
    }
}
