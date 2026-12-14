package com.loguard.processing.report;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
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
            + "\"failed_ips\":{\"doc_count\":81,\"ip_count\":{\"value\":16},\"ips\":{\"buckets\":["
            + "{\"key\":\"203.0.113.66\",\"doc_count\":37,\"users\":{\"value\":1}},"
            + "{\"key\":\"192.0.2.170\",\"doc_count\":12,\"users\":{\"value\":1}},"
            + "{\"key\":\"192.0.2.39\",\"doc_count\":12,\"users\":{\"value\":12}},"
            + "{\"key\":\"203.0.113.77\",\"doc_count\":20,\"users\":{\"value\":3}}]}},"
            + "\"by_service\":{\"buckets\":[{\"key\":\"auth-service\",\"doc_count\":5000,"
            + "\"requests\":{\"doc_count\":2000},\"server_errors\":{\"doc_count\":10}}]},"
            + "\"by_event\":{\"buckets\":[{\"key\":\"HTTP_REQUEST\",\"doc_count\":9000},{\"key\":\"LOGIN_FAILED\",\"doc_count\":57}]},"
            + "\"demo_markers\":{\"doc_count\":32}}}";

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
        for (String name : new String[]{"requests", "server_errors", "failed_ips", "by_service", "by_event", "demo_markers"}) {
            assertTrue(aggs.containsKey(name), "missing aggregation " + name);
        }
        assertEquals("ip", aggs.getJsonObject("failed_ips").getJsonObject("aggs")
                .getJsonObject("ips").getJsonObject("terms").getString("field"));
        assertEquals("SIM_.*", aggs.getJsonObject("by_event").getJsonObject("terms").getString("exclude"));
        assertEquals("user", aggs.getJsonObject("failed_ips").getJsonObject("aggs").getJsonObject("ips")
                .getJsonObject("aggs").getJsonObject("users").getJsonObject("cardinality").getString("field"));
    }

    @Test
    void aStrangeIpCannotChangeTheQuery() {
        String evil = "1.2.3.4\"}],\"size\":9999,\"x\":[{\"y\":\"";
        JsonObject body = json(ReportQueries.incidentLogsBody("BRUTE_FORCE", evil, "auth-service", FROM, TO, 5));
        assertEquals(5, body.getInt("size"));
        JsonArray filters = body.getJsonObject("query").getJsonObject("bool").getJsonArray("filter");
        assertEquals(3, filters.size());
        assertEquals(evil, filters.getJsonObject(1).getJsonObject("term").getString("ip"));
    }

    @Test
    void usesTheServiceWhenThereIsNoIp() {
        JsonObject body = json(ReportQueries.incidentLogsBody("ERROR_BURST", null, "api-service", FROM, TO, 5));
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
        assertEquals(new ReportData.IpRow("203.0.113.66", 37, 1, null), d.topFailedIps.get(0));
        assertEquals(4, d.topFailedIps.size());
        // equal counts: numeric IP order, so 192.0.2.39 comes before 192.0.2.170
        assertEquals("192.0.2.39", d.topFailedIps.get(2).ip());
        assertEquals(12, d.topFailedIps.get(2).users());
        assertEquals("192.0.2.170", d.topFailedIps.get(3).ip());
        assertEquals(16, d.failedIpCount);
        assertEquals(new ReportData.ServiceRow("auth-service", 5000, 2000, 10), d.logsByService.get(0));
        assertEquals(0.5, d.logsByService.get(0).errorRatePercent(), 0.001);
        assertEquals(new ReportData.Count("LOGIN_FAILED", 57), d.topEvents.get(1));
        assertEquals(32, d.demoMarkers);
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
        assertEquals("11:59:00 LOGIN_FAILED  WARN service=auth-service ip=203.0.113.66 user=admin latencyMs=48",
                lines.get(0));
        assertEquals("- HTTP_REQUEST", lines.get(1));
    }

    @Test
    void loginIncidentsAskForLoginEventsOnlyAndTheLastOnes() {
        JsonObject body = json(ReportQueries.incidentLogsBody("SUSPICIOUS_LOGIN", "198.51.100.102", "auth-service", FROM, TO, 5));
        JsonArray filters = body.getJsonObject("query").getJsonObject("bool").getJsonArray("filter");
        JsonArray events = filters.getJsonObject(2).getJsonObject("terms").getJsonArray("event");
        assertEquals(List.of("LOGIN_FAILED", "LOGIN_SUCCESS"), events.getValuesAs(JsonString::getString));
        assertEquals("desc", body.getJsonArray("sort").getJsonObject(0).getString("ts"));
        assertTrue(body.getBoolean("track_total_hits"));
        assertEquals("user", body.getJsonObject("aggs").getJsonObject("users").getJsonObject("cardinality").getString("field"));
    }

    @Test
    void errorBurstsShowApplicationErrorsAndLatencySpikesTheSlowestRequests() {
        JsonObject burst = json(ReportQueries.incidentLogsBody("ERROR_BURST", null, "api-service", FROM, TO, 5));
        JsonObject bool = burst.getJsonObject("query").getJsonObject("bool");
        assertEquals("ERROR", bool.getJsonArray("filter").getJsonObject(2).getJsonObject("term").getString("level"));
        assertEquals("HTTP_REQUEST", bool.getJsonArray("must_not").getJsonObject(0).getJsonObject("term").getString("event"));

        JsonObject slow = json(ReportQueries.incidentLogsBody("LATENCY_SPIKE", null, "api-service", FROM, TO, 5));
        assertEquals("desc", slow.getJsonArray("sort").getJsonObject(0).getString("latencyMs"));
    }

    @Test
    void incidentLinesComeInTimeOrderWithTheTotals() {
        String answer = "{\"hits\":{\"total\":{\"value\":12,\"relation\":\"eq\"},\"hits\":["
                + "{\"_source\":{\"ts\":\"2026-12-13T01:50:03Z\",\"event\":\"LOGIN_SUCCESS\",\"level\":\"INFO\"}},"
                + "{\"_source\":{\"ts\":\"2026-12-13T01:50:02Z\",\"event\":\"LOGIN_FAILED\",\"level\":\"WARN\"}}]},"
                + "\"aggregations\":{\"users\":{\"value\":3}}}";
        ReportQueries.IncidentLogs logs = ReportQueries.parseIncidentLogs("SUSPICIOUS_LOGIN", answer);
        assertTrue(logs.lines().get(0).startsWith("01:50:02 LOGIN_FAILED"));
        assertTrue(logs.lines().get(1).startsWith("01:50:03 LOGIN_SUCCESS"));
        assertEquals(12, logs.total());
        assertEquals(3, logs.users());

        ReportQueries.IncidentLogs slowest = ReportQueries.parseIncidentLogs("LATENCY_SPIKE", answer);
        assertTrue(slowest.lines().get(0).startsWith("01:50:03"), "slowest first, not reversed");
    }

    @Test
    void ipsAreComparedAsNumbers() {
        assertTrue(ReportQueries.compareIps("192.0.2.39", "192.0.2.170") < 0);
        assertTrue(ReportQueries.compareIps("10.0.0.1", "9.255.255.255") > 0);
        assertTrue(ReportQueries.compareIps("192.0.2.1", "2001:db8::1") < 0);
        assertTrue(ReportQueries.compareIps("2001:db8::1", "2001:db8::2") < 0);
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