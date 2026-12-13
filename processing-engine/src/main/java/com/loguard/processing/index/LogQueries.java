package com.loguard.processing.index;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.json.JsonValue;

import java.io.StringReader;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the Elasticsearch queries of the REST API and reads their answers (Student A).
 * Pure functions on JSON-P objects: no HTTP here (EsClient sends them), so they are unit tested.
 * User input is only ever put in JSON values through JSON-P, never glued into a JSON string.
 *
 *   search(...)        GET /api/logs/search      free text + filters, newest first
 *   related(...)       GET /api/alerts/{id}      the logs of the alert's IP or service around its time window
 *   summary(service)   GET /api/stats/summary    log count, HTTP requests and 5xx of the last 24 h
 *   timeseries(...)    GET /api/stats/timeseries per-minute traffic, 5xx, p95 latency, failed logins (UI charts)
 *   serviceActivity()  GET /api/system/health    per service: logs and average latency of the last 5 minutes
 */
public final class LogQueries {

    public static final String INDEX = "logs-*";
    static final int DEFAULT_SIZE = 50;
    static final int MAX_SIZE = 500;

    private LogQueries() {
    }

    /**
     * Parameters of GET /api/logs/search. Any of them may be null. from/to: ISO time or date math (now-15m).
     * q    = Lucene syntax (event:LOGIN_FAILED AND user:admin), for power users of the API.
     * text = plain words from the UI search box: never a syntax error, even for "/api/orders" (in Lucene
     *        syntax a leading / starts a regular expression).
     */
    public record Search(String q, String service, String level, String event, String ip,
                         String from, String to, Integer size, String text) {
    }

    public static JsonObject search(Search s) {
        JsonArrayBuilder must = Json.createArrayBuilder();
        String q = blankToNull(s.q());
        if (q != null) {
            must.add(Json.createObjectBuilder().add("query_string", Json.createObjectBuilder()
                    .add("query", q)
                    .add("default_operator", "AND")
                    .add("lenient", true)));
        }
        String text = blankToNull(s.text());
        if (text != null) {
            must.add(Json.createObjectBuilder().add("simple_query_string", Json.createObjectBuilder()
                    .add("query", text)
                    .add("default_operator", "AND")
                    .add("lenient", true)));
        }
        JsonArrayBuilder filter = Json.createArrayBuilder();
        addTerm(filter, "service", blankToNull(s.service()));
        addTerm(filter, "level", upper(s.level()));
        addTerm(filter, "event", upper(s.event()));
        addTerm(filter, "ip", blankToNull(s.ip()));
        String from = blankToNull(s.from());
        String to = blankToNull(s.to());
        if (from != null || to != null) {
            JsonObjectBuilder range = Json.createObjectBuilder();
            if (from != null) {
                range.add("gte", from);
            }
            if (to != null) {
                range.add("lte", to);
            }
            filter.add(Json.createObjectBuilder().add("range", Json.createObjectBuilder().add("ts", range)));
        }
        return Json.createObjectBuilder()
                .add("size", clampSize(s.size()))
                .add("track_total_hits", true)
                .add("sort", sortByTs("desc"))
                .add("query", Json.createObjectBuilder().add("bool", Json.createObjectBuilder()
                        .add("must", must)
                        .add("filter", filter)))
                .build();
    }

    /**
     * The logs behind an alert (guide 12.2): same IP (or, if no IP, same service), from 1 minute before
     * the window to 1 minute after it, oldest first.
     */
    public static JsonObject related(String ip, String service, Instant windowStart, Instant windowEnd, int size) {
        JsonArrayBuilder filter = Json.createArrayBuilder();
        if (ip != null && !ip.isBlank()) {
            addTerm(filter, "ip", ip);
        } else {
            addTerm(filter, "service", service);
        }
        filter.add(Json.createObjectBuilder().add("range", Json.createObjectBuilder().add("ts", Json.createObjectBuilder()
                .add("gte", windowStart.minusSeconds(60).toString())
                .add("lte", windowEnd.plusSeconds(60).toString()))));
        return Json.createObjectBuilder()
                .add("size", Math.max(1, Math.min(size, MAX_SIZE)))
                .add("sort", sortByTs("asc"))
                .add("query", Json.createObjectBuilder().add("bool", Json.createObjectBuilder().add("filter", filter)))
                .build();
    }

    /** Counts of the last 24 h in one request: all logs, HTTP requests, and HTTP requests with status >= 500. */
    public static JsonObject summary() {
        return summary(null);
    }

    /** Same, for one service only (null = all services). */
    public static JsonObject summary(String service) {
        JsonArrayBuilder filter = Json.createArrayBuilder()
                .add(range("now-24h", null));
        addTerm(filter, "service", blankToNull(service));
        return Json.createObjectBuilder()
                .add("size", 0)
                .add("track_total_hits", true)
                .add("query", Json.createObjectBuilder().add("bool", Json.createObjectBuilder().add("filter", filter)))
                .add("aggs", Json.createObjectBuilder().add("requests", requestsWithErrors()))
                .build();
    }

    /**
     * The data of the two Overview charts, one bucket per interval between from and to (empty buckets included):
     * HTTP requests and 5xx, p95 latencyMs, LOGIN_FAILED count. Also the SIM_INCIDENT_STARTED events
     * (incident markers) and the IP with the most LOGIN_FAILED (top attacker).
     */
    public static JsonObject timeseries(String service, Instant from, Instant to, int intervalSeconds) {
        JsonArrayBuilder filter = Json.createArrayBuilder()
                .add(range(from.toString(), to.toString()));
        addTerm(filter, "service", blankToNull(service));
        return Json.createObjectBuilder()
                .add("size", 0)
                .add("query", Json.createObjectBuilder().add("bool", Json.createObjectBuilder().add("filter", filter)))
                .add("aggs", Json.createObjectBuilder()
                        .add("perInterval", Json.createObjectBuilder()
                                .add("date_histogram", Json.createObjectBuilder()
                                        .add("field", "ts")
                                        .add("fixed_interval", intervalSeconds + "s")
                                        .add("min_doc_count", 0)
                                        .add("extended_bounds", Json.createObjectBuilder()
                                                .add("min", from.toEpochMilli())
                                                .add("max", to.toEpochMilli())))
                                .add("aggs", Json.createObjectBuilder()
                                        .add("requests", requestsWithErrors())
                                        .add("latency", Json.createObjectBuilder().add("percentiles", Json.createObjectBuilder()
                                                .add("field", "latencyMs")
                                                .add("percents", Json.createArrayBuilder().add(95))))
                                        .add("loginFailed", eventFilter("LOGIN_FAILED"))))
                        .add("incidents", Json.createObjectBuilder()
                                .add("filter", Json.createObjectBuilder().add("term", Json.createObjectBuilder().add("event", "SIM_INCIDENT_STARTED")))
                                .add("aggs", Json.createObjectBuilder().add("list", Json.createObjectBuilder()
                                        .add("top_hits", Json.createObjectBuilder()
                                                .add("size", 10)
                                                .add("sort", sortByTs("asc"))
                                                .add("_source", Json.createArrayBuilder().add("ts").add("service"))))))
                        .add("attackers", Json.createObjectBuilder()
                                .add("filter", Json.createObjectBuilder().add("term", Json.createObjectBuilder().add("event", "LOGIN_FAILED")))
                                .add("aggs", Json.createObjectBuilder().add("ips", Json.createObjectBuilder()
                                        .add("terms", Json.createObjectBuilder().add("field", "ip").add("size", 1))))))
                .build();
    }

    /** Per service over the last 5 minutes: number of logs, average latencyMs, time of the last log. */
    public static JsonObject serviceActivity() {
        return Json.createObjectBuilder()
                .add("size", 0)
                .add("query", range("now-5m", null))
                .add("aggs", Json.createObjectBuilder().add("services", Json.createObjectBuilder()
                        .add("terms", Json.createObjectBuilder().add("field", "service").add("size", 50))
                        .add("aggs", Json.createObjectBuilder()
                                .add("latency", Json.createObjectBuilder().add("avg", Json.createObjectBuilder().add("field", "latencyMs")))
                                .add("last", Json.createObjectBuilder().add("max", Json.createObjectBuilder().add("field", "ts"))))))
                .build();
    }

    /** Answer of search(): {"total": n, "hits": [ {log}, ... ]}. */
    public static JsonObject searchResult(String esAnswer) {
        JsonObject hits = parse(esAnswer).getJsonObject("hits");
        return Json.createObjectBuilder()
                .add("total", total(hits))
                .add("hits", sources(hits))
                .build();
    }

    /** The log documents of an answer, as a JSON array. */
    public static JsonArray hits(String esAnswer) {
        return sources(parse(esAnswer).getJsonObject("hits"));
    }

    /** Result of summary(). */
    public record Summary(long logs, long requests, long errors) {
        /** 5xx / requests in percent, 2 decimals; 0 when there was no request. */
        public double errorRatePercent() {
            return requests == 0 ? 0.0 : Math.round(errors * 10000.0 / requests) / 100.0;
        }
    }

    /**
     * Answer of timeseries() for the UI:
     * {"intervalSeconds": 60,
     *  "points": [{"t": "...Z", "requests": 120, "errors": 3, "errorRatePercent": 2.5, "p95LatencyMs": 210, "loginFailed": 0}, ...],
     *  "incidents": [{"ts": "...", "service": "api-service"}],
     *  "topAttacker": {"ip": "203.0.113.66", "count": 40}  (null if no failed login)}
     */
    public static JsonObject parseTimeseries(String esAnswer, int intervalSeconds) {
        JsonObject aggs = parse(esAnswer).getJsonObject("aggregations");
        JsonArrayBuilder points = Json.createArrayBuilder();
        for (JsonValue v : aggs.getJsonObject("perInterval").getJsonArray("buckets")) {
            JsonObject b = v.asJsonObject();
            JsonObject requests = b.getJsonObject("requests");
            long count = requests.getJsonNumber("doc_count").longValue();
            long errors = requests.getJsonObject("errors").getJsonNumber("doc_count").longValue();
            JsonObjectBuilder point = Json.createObjectBuilder()
                    .add("t", Instant.ofEpochMilli(b.getJsonNumber("key").longValue()).toString())
                    .add("requests", count)
                    .add("errors", errors)
                    .add("errorRatePercent", new Summary(0, count, errors).errorRatePercent())
                    .add("loginFailed", b.getJsonObject("loginFailed").getJsonNumber("doc_count").longValue());
            Double p95 = firstNumber(b.getJsonObject("latency").getJsonObject("values"));
            if (p95 == null) {
                point.addNull("p95LatencyMs");
            } else {
                point.add("p95LatencyMs", Math.round(p95));
            }
            points.add(point);
        }

        JsonArrayBuilder incidents = Json.createArrayBuilder();
        for (JsonValue hit : aggs.getJsonObject("incidents").getJsonObject("list").getJsonObject("hits").getJsonArray("hits")) {
            JsonObject source = hit.asJsonObject().getJsonObject("_source");
            if (source != null) {
                incidents.add(source);
            }
        }

        JsonObjectBuilder out = Json.createObjectBuilder()
                .add("intervalSeconds", intervalSeconds)
                .add("points", points)
                .add("incidents", incidents);
        JsonArray ips = aggs.getJsonObject("attackers").getJsonObject("ips").getJsonArray("buckets");
        if (ips.isEmpty()) {
            out.addNull("topAttacker");
        } else {
            JsonObject top = ips.getJsonObject(0);
            out.add("topAttacker", Json.createObjectBuilder()
                    .add("ip", top.getString("key"))
                    .add("count", top.getJsonNumber("doc_count").longValue()));
        }
        return out.build();
    }

    /** One service in the answer of serviceActivity(). avgLatencyMs and lastLog are null when unknown. */
    public record ServiceActivity(long logs, Long avgLatencyMs, Instant lastLog) {
    }

    public static Map<String, ServiceActivity> parseServiceActivity(String esAnswer) {
        Map<String, ServiceActivity> out = new LinkedHashMap<>();
        JsonArray buckets = parse(esAnswer).getJsonObject("aggregations").getJsonObject("services").getJsonArray("buckets");
        for (JsonValue v : buckets) {
            JsonObject b = v.asJsonObject();
            Double avg = number(b.getJsonObject("latency"), "value");
            Double last = number(b.getJsonObject("last"), "value");
            out.put(b.getString("key"), new ServiceActivity(
                    b.getJsonNumber("doc_count").longValue(),
                    avg == null ? null : Math.round(avg),
                    last == null ? null : Instant.ofEpochMilli(last.longValue())));
        }
        return out;
    }

    public static Summary parseSummary(String esAnswer) {
        JsonObject root = parse(esAnswer);
        JsonObject requests = root.getJsonObject("aggregations").getJsonObject("requests");
        return new Summary(total(root.getJsonObject("hits")),
                requests.getJsonNumber("doc_count").longValue(),
                requests.getJsonObject("errors").getJsonNumber("doc_count").longValue());
    }

    // ---------------------------------------------------------------- helpers

    /** {"range": {"ts": {"gte": from, "lte": to}}}; a null bound is left out. */
    private static JsonObject range(String from, String to) {
        JsonObjectBuilder bounds = Json.createObjectBuilder();
        if (from != null) {
            bounds.add("gte", from);
        }
        if (to != null) {
            bounds.add("lte", to);
        }
        return Json.createObjectBuilder().add("range", Json.createObjectBuilder().add("ts", bounds)).build();
    }

    /** HTTP_REQUEST events, with a sub-count of those with status >= 500. */
    private static JsonObject requestsWithErrors() {
        return Json.createObjectBuilder()
                .add("filter", Json.createObjectBuilder().add("term", Json.createObjectBuilder().add("event", "HTTP_REQUEST")))
                .add("aggs", Json.createObjectBuilder().add("errors", Json.createObjectBuilder()
                        .add("filter", Json.createObjectBuilder().add("range", Json.createObjectBuilder()
                                .add("status", Json.createObjectBuilder().add("gte", 500))))))
                .build();
    }

    private static JsonObject eventFilter(String event) {
        return Json.createObjectBuilder()
                .add("filter", Json.createObjectBuilder().add("term", Json.createObjectBuilder().add("event", event)))
                .build();
    }

    /** A numeric field that Elasticsearch sets to null when there was no value (avg/max of nothing). */
    private static Double number(JsonObject o, String field) {
        if (o == null) {
            return null;
        }
        JsonValue v = o.get(field);
        return v instanceof JsonNumber n ? n.doubleValue() : null;
    }

    /** The first number of an object such as {"95.0": 210.5}; null if absent or null. */
    private static Double firstNumber(JsonObject o) {
        if (o == null) {
            return null;
        }
        for (JsonValue v : o.values()) {
            if (v instanceof JsonNumber n) {
                return n.doubleValue();
            }
        }
        return null;
    }

    private static void addTerm(JsonArrayBuilder filter, String field, String value) {
        if (value != null) {
            filter.add(Json.createObjectBuilder().add("term", Json.createObjectBuilder().add(field, value)));
        }
    }

    private static JsonArray sortByTs(String order) {
        return Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("ts", Json.createObjectBuilder().add("order", order)))
                .build();
    }

    static int clampSize(Integer size) {
        if (size == null) {
            return DEFAULT_SIZE;
        }
        return Math.max(1, Math.min(size, MAX_SIZE));
    }

    private static long total(JsonObject hits) {
        JsonValue total = hits.get("total");
        if (total instanceof JsonObject t) {
            return t.getJsonNumber("value").longValue();
        }
        return total == null ? 0 : hits.getJsonNumber("total").longValue();
    }

    private static JsonArray sources(JsonObject hits) {
        JsonArrayBuilder out = Json.createArrayBuilder();
        for (JsonValue hit : hits.getJsonArray("hits")) {
            JsonObject source = hit.asJsonObject().getJsonObject("_source");
            if (source != null) {
                out.add(source);
            }
        }
        return out.build();
    }

    private static JsonObject parse(String json) {
        try (JsonReader reader = Json.createReader(new StringReader(json))) {
            return reader.readObject();
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String upper(String value) {
        String v = blankToNull(value);
        return v == null ? null : v.toUpperCase(Locale.ROOT);
    }
}
