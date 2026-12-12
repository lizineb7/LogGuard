package com.loguard.processing.index;

import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class LogQueriesTest {

    private static LogQueries.Search search(String q, String service, String level, String event, String from, Integer size) {
        return new LogQueries.Search(q, service, level, event, null, from, null, size);
    }

    @Test
    void emptySearchMatchesEverythingNewestFirst() {
        JsonObject query = LogQueries.search(search(null, null, null, null, null, null));
        assertEquals(50, query.getInt("size"));
        assertEquals("desc", query.getJsonArray("sort").getJsonObject(0).getJsonObject("ts").getString("order"));
        JsonObject bool = query.getJsonObject("query").getJsonObject("bool");
        assertTrue(bool.getJsonArray("must").isEmpty());
        assertTrue(bool.getJsonArray("filter").isEmpty());
    }

    @Test
    void filtersBecomeTermsAndLevelIsUppercased() {
        JsonObject query = LogQueries.search(search("admin", "auth-service", "warn", "login_failed", "now-15m", 10));
        JsonObject bool = query.getJsonObject("query").getJsonObject("bool");
        assertEquals("admin", bool.getJsonArray("must").getJsonObject(0).getJsonObject("query_string").getString("query"));
        JsonArray filter = bool.getJsonArray("filter");
        assertEquals("auth-service", filter.getJsonObject(0).getJsonObject("term").getString("service"));
        assertEquals("WARN", filter.getJsonObject(1).getJsonObject("term").getString("level"));
        assertEquals("LOGIN_FAILED", filter.getJsonObject(2).getJsonObject("term").getString("event"));
        assertEquals("now-15m", filter.getJsonObject(3).getJsonObject("range").getJsonObject("ts").getString("gte"));
        assertEquals(10, query.getInt("size"));
    }

    @Test
    void userInputCannotBreakTheJson() {
        String evil = "x\"}},{\"match_all\":{";
        JsonObject query = LogQueries.search(search(evil, null, null, null, null, null));
        String q = query.getJsonObject("query").getJsonObject("bool").getJsonArray("must")
                .getJsonObject(0).getJsonObject("query_string").getString("query");
        assertEquals(evil, q);   // kept as one string value
    }

    @Test
    void sizeIsClamped() {
        assertEquals(1, LogQueries.clampSize(0));
        assertEquals(500, LogQueries.clampSize(100_000));
        assertEquals(50, LogQueries.clampSize(null));
    }

    @Test
    void relatedLogsUseTheIpAndOneMinuteAroundTheWindow() {
        Instant start = Instant.parse("2026-12-11T10:00:00Z");
        Instant end = Instant.parse("2026-12-11T10:00:30Z");
        JsonArray filter = LogQueries.related("203.0.113.66", "auth-service", start, end, 200)
                .getJsonObject("query").getJsonObject("bool").getJsonArray("filter");
        assertEquals("203.0.113.66", filter.getJsonObject(0).getJsonObject("term").getString("ip"));
        JsonObject ts = filter.getJsonObject(1).getJsonObject("range").getJsonObject("ts");
        assertEquals("2026-12-11T09:59:00Z", ts.getString("gte"));
        assertEquals("2026-12-11T10:01:30Z", ts.getString("lte"));
    }

    @Test
    void relatedLogsUseTheServiceWhenThereIsNoIp() {
        Instant t = Instant.parse("2026-12-11T10:00:00Z");
        JsonArray filter = LogQueries.related(null, "api-service", t, t, 200)
                .getJsonObject("query").getJsonObject("bool").getJsonArray("filter");
        assertEquals("api-service", filter.getJsonObject(0).getJsonObject("term").getString("service"));
    }

    @Test
    void readsASearchAnswer() {
        String answer = """
                {"took":3,"hits":{"total":{"value":2,"relation":"eq"},"hits":[
                  {"_index":"logs-2026.12.11","_id":"a","_source":{"service":"auth-service","event":"LOGIN_FAILED"}},
                  {"_index":"logs-2026.12.11","_id":"b","_source":{"service":"api-service","event":"ORDER_CREATED"}}]}}
                """;
        JsonObject result = LogQueries.searchResult(answer);
        assertEquals(2, result.getInt("total"));
        assertEquals("LOGIN_FAILED", result.getJsonArray("hits").getJsonObject(0).getString("event"));
        assertEquals(2, LogQueries.hits(answer).size());
    }

    @Test
    void readsTheSummaryAndComputesTheErrorRate() {
        String answer = """
                {"hits":{"total":{"value":5000,"relation":"eq"},"hits":[]},
                 "aggregations":{"requests":{"doc_count":2000,"errors":{"doc_count":61}}}}
                """;
        LogQueries.Summary s = LogQueries.parseSummary(answer);
        assertEquals(5000, s.logs());
        assertEquals(2000, s.requests());
        assertEquals(61, s.errors());
        assertEquals(3.05, s.errorRatePercent());
        assertEquals(0.0, new LogQueries.Summary(0, 0, 0).errorRatePercent());
    }
}
