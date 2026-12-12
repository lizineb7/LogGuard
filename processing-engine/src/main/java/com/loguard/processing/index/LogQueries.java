package com.loguard.processing.index;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.json.JsonValue;

import java.io.StringReader;
import java.time.Instant;
import java.util.Locale;

/**
 * Builds the Elasticsearch queries of the REST API and reads their answers (Student A).
 * Pure functions on JSON-P objects: no HTTP here (EsClient sends them), so they are unit tested.
 * User input is only ever put in JSON values through JSON-P, never glued into a JSON string.
 *
 *   search(...)        GET /api/logs/search   free text + filters, newest first
 *   related(...)       GET /api/alerts/{id}   the logs of the alert's IP or service around its time window
 *   summary()          GET /api/stats/summary log count, HTTP requests and 5xx of the last 24 h
 */
public final class LogQueries {

    public static final String INDEX = "logs-*";
    static final int DEFAULT_SIZE = 50;
    static final int MAX_SIZE = 500;

    private LogQueries() {
    }

    /** Parameters of GET /api/logs/search. Any of them may be null. from/to: ISO time or date math (now-15m). */
    public record Search(String q, String service, String level, String event, String ip,
                         String from, String to, Integer size) {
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
        return Json.createObjectBuilder()
                .add("size", 0)
                .add("track_total_hits", true)
                .add("query", Json.createObjectBuilder().add("range", Json.createObjectBuilder()
                        .add("ts", Json.createObjectBuilder().add("gte", "now-24h"))))
                .add("aggs", Json.createObjectBuilder().add("requests", Json.createObjectBuilder()
                        .add("filter", Json.createObjectBuilder().add("term", Json.createObjectBuilder().add("event", "HTTP_REQUEST")))
                        .add("aggs", Json.createObjectBuilder().add("errors", Json.createObjectBuilder()
                                .add("filter", Json.createObjectBuilder().add("range", Json.createObjectBuilder()
                                        .add("status", Json.createObjectBuilder().add("gte", 500))))))))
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

    public static Summary parseSummary(String esAnswer) {
        JsonObject root = parse(esAnswer);
        JsonObject requests = root.getJsonObject("aggregations").getJsonObject("requests");
        return new Summary(total(root.getJsonObject("hits")),
                requests.getJsonNumber("doc_count").longValue(),
                requests.getJsonObject("errors").getJsonNumber("doc_count").longValue());
    }

    // ---------------------------------------------------------------- helpers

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
