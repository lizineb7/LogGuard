package com.loguard.processing.report;

import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonException;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import java.io.StringReader;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * The Elasticsearch side of the report: builds the search bodies and reads the answers.
 * Pure functions (no network), so they can be unit-tested with a sample answer.
 * Values that come from logs (an IP, a service name) always go through the JSON builder,
 * never through string concatenation, so a strange value cannot change the query.
 */
final class ReportQueries {

    static final String HTTP_REQUEST = "HTTP_REQUEST";
    static final String LOGIN_FAILED = "LOGIN_FAILED";

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    private ReportQueries() {
    }

    // ------------------------------------------------------------ query bodies

    /** One search with size 0 and aggregations: totals, HTTP requests/errors, top IPs, services, events. */
    static String statsBody(Instant from, Instant to) {
        JsonObject serverErrors = Json.createObjectBuilder()
                .add("bool", Json.createObjectBuilder()
                        .add("filter", Json.createArrayBuilder()
                                .add(term("event", HTTP_REQUEST))
                                .add(Json.createObjectBuilder()
                                        .add("range", Json.createObjectBuilder()
                                                .add("status", Json.createObjectBuilder().add("gte", 500))))))
                .build();

        JsonObjectBuilder aggs = Json.createObjectBuilder()
                .add("requests", Json.createObjectBuilder().add("filter", term("event", HTTP_REQUEST)))
                .add("server_errors", Json.createObjectBuilder().add("filter", serverErrors))
                .add("failed_ips", Json.createObjectBuilder()
                        .add("filter", term("event", LOGIN_FAILED))
                        .add("aggs", Json.createObjectBuilder().add("ips", terms("ip", 10))))
                .add("by_service", terms("service", 10))
                .add("by_event", terms("event", 10));

        return Json.createObjectBuilder()
                .add("size", 0)
                .add("track_total_hits", true)
                .add("query", timeRange(from, to, false))
                .add("aggs", aggs)
                .build()
                .toString();
    }

    /** The first few log lines around one alert: same source IP (or service) inside the alert window. */
    static String incidentLogsBody(String sourceIp, String service, Instant start, Instant end, int size) {
        JsonArrayBuilder filters = Json.createArrayBuilder().add(timeRange(start, end, true));
        if (sourceIp != null && !sourceIp.isBlank()) {
            filters.add(term("ip", sourceIp));
        } else if (service != null && !service.isBlank()) {
            filters.add(term("service", service));
        }
        JsonArrayBuilder fields = Json.createArrayBuilder()
                .add("ts").add("event").add("level").add("service").add("ip")
                .add("user").add("path").add("reason").add("status").add("latencyMs");
        return Json.createObjectBuilder()
                .add("size", size)
                .add("sort", Json.createArrayBuilder().add(Json.createObjectBuilder().add("ts", "asc")))
                .add("_source", fields)
                .add("query", Json.createObjectBuilder()
                        .add("bool", Json.createObjectBuilder().add("filter", filters)))
                .build()
                .toString();
    }

    private static JsonObject term(String field, String value) {
        return Json.createObjectBuilder()
                .add("term", Json.createObjectBuilder().add(field, value))
                .build();
    }

    private static JsonObject terms(String field, int size) {
        return Json.createObjectBuilder()
                .add("terms", Json.createObjectBuilder().add("field", field).add("size", size))
                .build();
    }

    private static JsonObject timeRange(Instant from, Instant to, boolean toInclusive) {
        JsonObjectBuilder range = Json.createObjectBuilder()
                .add("gte", from.toString())
                .add(toInclusive ? "lte" : "lt", to.toString());
        return Json.createObjectBuilder()
                .add("range", Json.createObjectBuilder().add("ts", range))
                .build();
    }

    // ------------------------------------------------------------ answers

    /** Copies the numbers and top lists from the aggregation answer into the report data. */
    static void applyStats(String json, ReportData d) {
        JsonObject root = parse(json);
        JsonObject hits = obj(root, "hits");
        d.totalLogs = totalHits(hits);
        JsonObject aggs = obj(root, "aggregations");
        d.requests = longOf(obj(aggs, "requests"), "doc_count");
        d.serverErrors = longOf(obj(aggs, "server_errors"), "doc_count");
        d.topFailedIps = buckets(obj(obj(aggs, "failed_ips"), "ips"));
        d.logsByService = buckets(obj(aggs, "by_service"));
        d.topEvents = buckets(obj(aggs, "by_event"));
    }

    /** One readable text line per hit, e.g. "2026-12-12 11:59:00 LOGIN_FAILED WARN ip=1.2.3.4 user=admin". */
    static List<String> parseLogLines(String json) {
        List<String> lines = new ArrayList<>();
        JsonObject hits = obj(parse(json), "hits");
        if (hits == null || !hits.containsKey("hits")
                || hits.get("hits").getValueType() != JsonValue.ValueType.ARRAY) {
            return lines;
        }
        for (JsonValue hit : hits.getJsonArray("hits")) {
            if (hit.getValueType() != JsonValue.ValueType.OBJECT) {
                continue;
            }
            JsonObject source = obj(hit.asJsonObject(), "_source");
            if (source != null) {
                lines.add(formatLine(source));
            }
        }
        return lines;
    }

    private static String formatLine(JsonObject s) {
        StringBuilder sb = new StringBuilder();
        sb.append(shortTime(text(s, "ts")));
        for (String key : new String[]{"event", "level"}) {
            String v = text(s, key);
            if (v != null) {
                sb.append(' ').append(v);
            }
        }
        for (String key : new String[]{"service", "ip", "user", "path", "reason", "status", "latencyMs"}) {
            String v = text(s, key);
            if (v != null && !v.isEmpty()) {
                sb.append(' ').append(key).append('=').append(v);
            }
        }
        return sb.toString();
    }

    private static String shortTime(String ts) {
        if (ts == null) {
            return "-";
        }
        try {
            return TIME.format(Instant.parse(ts));
        } catch (RuntimeException e) {
            return ts;
        }
    }

    // ------------------------------------------------------------ JSON helpers

    private static JsonObject parse(String json) {
        try (JsonReader reader = Json.createReader(new StringReader(json))) {
            return reader.readObject();
        } catch (JsonException | IllegalStateException e) {
            throw new ReportException(503, "search_unavailable", "The log search returned an unreadable answer");
        }
    }

    /** The object under key, or null when it is missing or not an object (never throws). */
    private static JsonObject obj(JsonObject parent, String key) {
        if (parent != null && parent.containsKey(key)
                && parent.get(key).getValueType() == JsonValue.ValueType.OBJECT) {
            return parent.getJsonObject(key);
        }
        return null;
    }

    private static long longOf(JsonObject o, String key) {
        if (o == null || !o.containsKey(key)) {
            return 0;
        }
        JsonValue v = o.get(key);
        return v.getValueType() == JsonValue.ValueType.NUMBER ? ((JsonNumber) v).longValue() : 0;
    }

    /** hits.total is {"value": n, ...} in Elasticsearch 7 and 8, or a plain number in old style answers. */
    private static long totalHits(JsonObject hits) {
        if (hits == null || !hits.containsKey("total")) {
            return 0;
        }
        JsonValue total = hits.get("total");
        if (total.getValueType() == JsonValue.ValueType.NUMBER) {
            return ((JsonNumber) total).longValue();
        }
        return total.getValueType() == JsonValue.ValueType.OBJECT ? longOf(total.asJsonObject(), "value") : 0;
    }

    private static String text(JsonObject o, String key) {
        if (!o.containsKey(key)) {
            return null;
        }
        JsonValue v = o.get(key);
        switch (v.getValueType()) {
            case STRING:
                return ((JsonString) v).getString();
            case NULL:
                return null;
            default:
                return v.toString();
        }
    }

    private static List<ReportData.Count> buckets(JsonObject agg) {
        List<ReportData.Count> out = new ArrayList<>();
        if (agg == null || !agg.containsKey("buckets")
                || agg.get("buckets").getValueType() != JsonValue.ValueType.ARRAY) {
            return out;
        }
        for (JsonValue v : agg.getJsonArray("buckets")) {
            if (v.getValueType() != JsonValue.ValueType.OBJECT) {
                continue;
            }
            JsonObject bucket = v.asJsonObject();
            String key = text(bucket, "key");
            out.add(new ReportData.Count(key == null ? "-" : key, longOf(bucket, "doc_count")));
        }
        return out;
    }
}