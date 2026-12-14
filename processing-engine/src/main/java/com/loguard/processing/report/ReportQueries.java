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
import java.util.Collections;
import java.util.Comparator;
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
    static final String LOGIN_SUCCESS = "LOGIN_SUCCESS";
    /** SIM_INCIDENT_STARTED / _ENDED: markers of the demo, not traffic. Left out of the top events. */
    static final String DEMO_PREFIX = "SIM_";
    static final int TOP = 10;

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC);

    /** The lines of one incident and how many match in total. */
    record IncidentLogs(List<String> lines, long total, long users) {
    }

    private ReportQueries() {
    }

    // ------------------------------------------------------------ query bodies

    /**
     * One search with size 0 and aggregations: totals, HTTP requests/errors, top IPs with failed logins (and how
     * many users each tried), logs and 5xx per service, top events without the demo markers.
     */
    static String statsBody(Instant from, Instant to) {
        JsonObjectBuilder aggs = Json.createObjectBuilder()
                .add("requests", Json.createObjectBuilder().add("filter", term("event", HTTP_REQUEST)))
                .add("server_errors", Json.createObjectBuilder().add("filter", serverErrors()))
                .add("failed_ips", Json.createObjectBuilder()
                        .add("filter", term("event", LOGIN_FAILED))
                        .add("aggs", Json.createObjectBuilder()
                                .add("ips", Json.createObjectBuilder()
                                        .add("terms", Json.createObjectBuilder().add("field", "ip").add("size", TOP))
                                        .add("aggs", Json.createObjectBuilder().add("users", cardinality("user"))))
                                .add("ip_count", cardinality("ip"))))
                .add("by_service", Json.createObjectBuilder()
                        .add("terms", Json.createObjectBuilder().add("field", "service").add("size", TOP))
                        .add("aggs", Json.createObjectBuilder()
                                .add("requests", Json.createObjectBuilder().add("filter", term("event", HTTP_REQUEST)))
                                .add("server_errors", Json.createObjectBuilder().add("filter", serverErrors()))))
                .add("by_event", Json.createObjectBuilder()
                        .add("terms", Json.createObjectBuilder().add("field", "event").add("size", TOP)
                                .add("exclude", DEMO_PREFIX + ".*")))
                .add("demo_markers", Json.createObjectBuilder()
                        .add("filter", Json.createObjectBuilder()
                                .add("prefix", Json.createObjectBuilder().add("event", DEMO_PREFIX))));

        return Json.createObjectBuilder()
                .add("size", 0)
                .add("track_total_hits", true)
                .add("query", timeRange(from, to, false))
                .add("aggs", aggs)
                .build()
                .toString();
    }

    /**
     * The log lines that explain one alert, chosen by rule (inside the alert window, same IP or else same service):
     * <ul>
     *   <li>BRUTE_FORCE, SUSPICIOUS_LOGIN: only LOGIN_FAILED / LOGIN_SUCCESS (no HTTP_REQUEST duplicates), the LAST
     *       ones, so the success that made a SUSPICIOUS_LOGIN is shown;</li>
     *   <li>ERROR_BURST: the ERROR lines of the application (INTERNAL_ERROR), not their HTTP_REQUEST twins;</li>
     *   <li>LATENCY_SPIKE: the slowest HTTP requests.</li>
     * </ul>
     * Also counts all matching lines (track_total_hits) and the different user names.
     */
    static String incidentLogsBody(String rule, String sourceIp, String service, Instant start, Instant end, int size) {
        JsonArrayBuilder filters = Json.createArrayBuilder().add(timeRange(start, end, true));
        if (sourceIp != null && !sourceIp.isBlank()) {
            filters.add(term("ip", sourceIp));
        } else if (service != null && !service.isBlank()) {
            filters.add(term("service", service));
        }
        JsonObjectBuilder bool = Json.createObjectBuilder();
        String sortField = "ts";
        if (isLoginRule(rule)) {
            filters.add(Json.createObjectBuilder().add("terms", Json.createObjectBuilder()
                    .add("event", Json.createArrayBuilder().add(LOGIN_FAILED).add(LOGIN_SUCCESS))));
        } else if ("ERROR_BURST".equals(rule)) {
            filters.add(term("level", "ERROR"));
            bool.add("must_not", Json.createArrayBuilder().add(term("event", HTTP_REQUEST)));
        } else if ("LATENCY_SPIKE".equals(rule)) {
            filters.add(term("event", HTTP_REQUEST));
            sortField = "latencyMs";
        }
        bool.add("filter", filters);

        JsonArrayBuilder fields = Json.createArrayBuilder()
                .add("ts").add("event").add("level").add("service").add("ip")
                .add("user").add("path").add("reason").add("status").add("latencyMs");
        return Json.createObjectBuilder()
                .add("size", size)
                .add("track_total_hits", true)
                .add("sort", Json.createArrayBuilder().add(Json.createObjectBuilder().add(sortField, "desc")))
                .add("_source", fields)
                .add("query", Json.createObjectBuilder().add("bool", bool))
                .add("aggs", Json.createObjectBuilder().add("users", cardinality("user")))
                .build()
                .toString();
    }

    static boolean isLoginRule(String rule) {
        return "BRUTE_FORCE".equals(rule) || "SUSPICIOUS_LOGIN".equals(rule);
    }

    private static JsonObject serverErrors() {
        return Json.createObjectBuilder()
                .add("bool", Json.createObjectBuilder()
                        .add("filter", Json.createArrayBuilder()
                                .add(term("event", HTTP_REQUEST))
                                .add(Json.createObjectBuilder()
                                        .add("range", Json.createObjectBuilder()
                                                .add("status", Json.createObjectBuilder().add("gte", 500))))))
                .build();
    }

    private static JsonObject term(String field, String value) {
        return Json.createObjectBuilder()
                .add("term", Json.createObjectBuilder().add(field, value))
                .build();
    }

    private static JsonObject cardinality(String field) {
        return Json.createObjectBuilder()
                .add("cardinality", Json.createObjectBuilder().add("field", field))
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
        d.totalLogs = totalHits(obj(root, "hits"));
        JsonObject aggs = obj(root, "aggregations");
        d.requests = longOf(obj(aggs, "requests"), "doc_count");
        d.serverErrors = longOf(obj(aggs, "server_errors"), "doc_count");

        JsonObject failed = obj(aggs, "failed_ips");
        d.failedIpCount = longOf(obj(failed, "ip_count"), "value");
        List<ReportData.IpRow> ips = new ArrayList<>();
        for (JsonObject b : buckets(obj(failed, "ips"))) {
            ips.add(new ReportData.IpRow(keyOf(b), longOf(b, "doc_count"), longOf(obj(b, "users"), "value"), null));
        }
        ips.sort(Comparator.comparingLong(ReportData.IpRow::failed).reversed()
                .thenComparing(ReportData.IpRow::ip, ReportQueries::compareIps));
        d.topFailedIps = ips;

        List<ReportData.ServiceRow> services = new ArrayList<>();
        for (JsonObject b : buckets(obj(aggs, "by_service"))) {
            services.add(new ReportData.ServiceRow(keyOf(b), longOf(b, "doc_count"),
                    longOf(obj(b, "requests"), "doc_count"), longOf(obj(b, "server_errors"), "doc_count")));
        }
        d.logsByService = services;

        List<ReportData.Count> events = new ArrayList<>();
        for (JsonObject b : buckets(obj(aggs, "by_event"))) {
            events.add(new ReportData.Count(keyOf(b), longOf(b, "doc_count")));
        }
        d.topEvents = events;
        d.demoMarkers = longOf(obj(aggs, "demo_markers"), "doc_count");
    }

    /**
     * The lines of an incident, oldest first (the slowest first for LATENCY_SPIKE), plus the total number of
     * matching lines and of different users.
     */
    static IncidentLogs parseIncidentLogs(String rule, String json) {
        JsonObject root = parse(json);
        List<String> lines = parseLogLines(root);
        if (!"LATENCY_SPIKE".equals(rule)) {
            Collections.reverse(lines);   // asked newest first (to get the last lines), shown in time order
        }
        long total = Math.max(totalHits(obj(root, "hits")), lines.size());
        long users = longOf(obj(obj(root, "aggregations"), "users"), "value");
        return new IncidentLogs(lines, total, users);
    }

    /** One readable text line per hit, e.g. "11:59:00 LOGIN_FAILED  WARN ip=1.2.3.4 user=admin". */
    static List<String> parseLogLines(String json) {
        return parseLogLines(parse(json));
    }

    private static List<String> parseLogLines(JsonObject root) {
        List<String> lines = new ArrayList<>();
        JsonObject hits = obj(root, "hits");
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

    /** "11:59:00 LOGIN_FAILED  WARN service=..." (the day is in the incident title; the event is padded to align). */
    private static String formatLine(JsonObject s) {
        StringBuilder sb = new StringBuilder();
        sb.append(shortTime(text(s, "ts")));
        String event = text(s, "event");
        if (event != null) {
            sb.append(' ').append(String.format("%-13s", event));
        }
        String level = text(s, "level");
        if (level != null) {
            sb.append(' ').append(level);
        }
        for (String key : new String[]{"service", "ip", "user", "path", "reason", "status", "latencyMs"}) {
            String v = text(s, key);
            if (v != null && !v.isEmpty()) {
                sb.append(' ').append(key).append('=').append(v);
            }
        }
        return sb.toString().stripTrailing();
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

    /** IPv4 addresses in numeric order (192.0.2.39 before 192.0.2.170); anything else as text, after them. */
    static int compareIps(String a, String b) {
        long x = ipv4Value(a);
        long y = ipv4Value(b);
        if (x >= 0 && y >= 0) {
            return Long.compare(x, y);
        }
        if (x >= 0 || y >= 0) {
            return x >= 0 ? -1 : 1;
        }
        return a.compareTo(b);
    }

    private static long ipv4Value(String ip) {
        String[] parts = ip == null ? new String[0] : ip.split("\\.");
        if (parts.length != 4) {
            return -1;
        }
        long value = 0;
        for (String p : parts) {
            try {
                int octet = Integer.parseInt(p);
                if (octet < 0 || octet > 255) {
                    return -1;
                }
                value = value * 256 + octet;
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return value;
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

    private static String keyOf(JsonObject bucket) {
        String key = text(bucket, "key");
        return key == null ? "-" : key;
    }

    private static List<JsonObject> buckets(JsonObject agg) {
        List<JsonObject> out = new ArrayList<>();
        if (agg == null || !agg.containsKey("buckets")
                || agg.get("buckets").getValueType() != JsonValue.ValueType.ARRAY) {
            return out;
        }
        for (JsonValue v : agg.getJsonArray("buckets")) {
            if (v.getValueType() == JsonValue.ValueType.OBJECT) {
                out.add(v.asJsonObject());
            }
        }
        return out;
    }
}
