package com.loguard.processing.report;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportQueriesTest {

    private static final Instant FROM = Instant.parse("2026-12-11T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-12T00:00:00Z");

    private static final String STATS_ANSWER = "{\"took\":3,\"hits\":{\"total\":{\"value\":12345,\"relation\":\"eq\"},\"hits\":[]},"
            + "\"aggregations\":{"
            + "\"requests\":{\"doc_count\":2825},"
            + "\"server_errors\":{\"doc_count\":79},"
            + "\"failed_ips\":{\"doc_count\":57,\"ips\":{\"buckets\":["
            + "{\"key\":\"203.0.113.66\",\"doc_count\":37},{\"key\":\"203.0.113.77\",\"doc_count\":20}]}},"
            + "\"by_service\":{\"buckets\":[{\"key\":\"auth-service\",\"doc_count\":5000}]},"
            + "\"by_event\":{\"buckets\":[{\"key\":\"HTTP_REQUEST\",\"doc_count\":9000},{\"key\":\"LOGIN_FAILED\",\"doc_count\":57}]}}}";

    private static JsonObject json(String text) {
        try (JsonReader reader = Json.createReader(new StringReader(text))) {
            return reader.readObject();
        }
    }

    @Test
    void statsBodyAsksForExactTotalsAndAllAggregations() {
        JsonObject body = json(ReportQueries.statsBody(FROM, TO));
        assertEquals(0, body.getInt("size"));
        assertTrue(body.getBoolean("track_total_hits"));
        JsonObject range = body.getJsonObject("query").getJsonObject("range").getJsonObject("ts");
        assertEquals("2026-12-11T00:00:00Z", range.getString("gte"));
        assertEquals("2026-12-12T00:00:00Z", range.getString("lt"));
        JsonObject aggs = body.getJsonObject("aggs");
        for (String name : new String[]{"requests", "server_errors", "failed_ips", "by_service", "by_event"}) {
            assertTrue(aggs.containsKey(name), "missing aggregation " + name);
        }
        assertEquals("ip", aggs.getJsonObject("failed_ips").getJsonObject("aggs")
                .getJsonObject("ips").getJsonObject("terms").getString("field"));
    }

    @Test
    void aStrangeIpCannotChangeTheQuery() {
        String evil = "1.2.3.4\"}],\"size\":9999,\"x\":[{\"y\":\"";
        JsonObject body = json(ReportQueries.incidentLogsBody(evil, "auth-service", FROM, TO, 5));
        assertEquals(5, body.getInt("size"));
        JsonArray filters = body.getJsonObject("query").getJsonObject("bool").getJsonArray("filter");
        assertEquals(2, filters.size());
        assertEquals(evil, filters.getJsonObject(1).getJsonObject("term").getString("ip"));
    }

    @Test
    void usesTheServiceWhenThereIsNoIp() {
        JsonObject body = json(ReportQueries.incidentLogsBody(null, "api-service", FROM, TO, 5));
        JsonArray filters = body.getJsonObject("query").getJsonObject("bool").getJsonArray("filter");
        assertEquals("api-service", filters.getJsonObject(1).getJsonObject("term").getString("service"));
        assertEquals("2026-12-12T00:00:00Z",
                filters.getJsonObject(0).getJsonObject("range").getJsonObject("ts").getString("lte"));
    }

    @Test
    void readsTheStatsAnswer() {
        ReportData d = new ReportData();
        ReportQueries.applyStats(STATS_ANSWER, d);
        assertEquals(12345, d.totalLogs);
        assertEquals(2825, d.requests);
        assertEquals(79, d.serverErrors);
        assertEquals(new ReportData.Count("203.0.113.66", 37), d.topFailedIps.get(0));
        assertEquals(2, d.topFailedIps.size());
        assertEquals(new ReportData.Count("auth-service", 5000), d.logsByService.get(0));
        assertEquals(new ReportData.Count("LOGIN_FAILED", 57), d.topEvents.get(1));
        assertEquals(2.8, d.errorRatePercent(), 0.05);
    }

    @Test
    void anEmptyIndexGivesZeroesNotErrors() {
        ReportData d = new ReportData();
        ReportQueries.applyStats("{\"hits\":{\"total\":{\"value\":0,\"relation\":\"eq\"},\"hits\":[]}}", d);
        assertEquals(0, d.totalLogs);
        assertEquals(0, d.requests);
        assertTrue(d.topFailedIps.isEmpty());
        assertEquals(0.0, d.errorRatePercent(), 0.0001);
    }

    @Test
    void formatsLogLines() {
        String answer = "{\"hits\":{\"hits\":[{\"_source\":{\"ts\":\"2026-12-12T11:59:00.123Z\",\"event\":\"LOGIN_FAILED\","
                + "\"level\":\"WARN\",\"service\":\"auth-service\",\"ip\":\"203.0.113.66\",\"user\":\"admin\",\"latencyMs\":48}},"
                + "{\"_source\":{\"event\":\"HTTP_REQUEST\"}}]}}";
        List<String> lines = ReportQueries.parseLogLines(answer);
        assertEquals(2, lines.size());
        assertEquals("2026-12-12 11:59:00 LOGIN_FAILED WARN service=auth-service ip=203.0.113.66 user=admin latencyMs=48",
                lines.get(0));
        assertEquals("- HTTP_REQUEST", lines.get(1));
    }

    @Test
    void noHitsGivesNoLines() {
        assertTrue(ReportQueries.parseLogLines("{\"hits\":{\"hits\":[]}}").isEmpty());
        assertTrue(ReportQueries.parseLogLines("{}").isEmpty());
    }

    @Test
    void anUnreadableAnswerIsAServiceProblem() {
        ReportException e = assertThrows(ReportException.class,
                () -> ReportQueries.applyStats("this is not json", new ReportData()));
        assertEquals(503, e.getStatus());
    }
}