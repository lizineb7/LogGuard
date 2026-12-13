package com.loguard.processing.report;

import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.Severity;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReportParamsTest {

    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    private static void assertBadRequest(String from, String to, String severity, String status) {
        ReportException e = assertThrows(ReportException.class,
                () -> ReportParams.parse(from, to, severity, status, NOW));
        assertEquals(400, e.getStatus());
    }

    @Test
    void defaultsToTheLast24Hours() {
        ReportParams p = ReportParams.parse(null, null, null, null, NOW);
        assertEquals(NOW, p.to());
        assertEquals(Instant.parse("2026-12-11T12:00:00Z"), p.from());
        assertNull(p.severity());
        assertNull(p.status());
    }

    @Test
    void aDateOnlyToIncludesThatWholeDay() {
        ReportParams p = ReportParams.parse("2026-12-01", "2026-12-12", null, null, NOW);
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), p.from());
        assertEquals(Instant.parse("2026-12-13T00:00:00Z"), p.to());
    }

    @Test
    void acceptsUtcTimestamps() {
        ReportParams p = ReportParams.parse("2026-12-12T10:00:00Z", "2026-12-12T11:30:00Z", null, null, NOW);
        assertEquals(Instant.parse("2026-12-12T10:00:00Z"), p.from());
        assertEquals(Instant.parse("2026-12-12T11:30:00Z"), p.to());
    }

    @Test
    void filtersAreCaseInsensitive() {
        ReportParams p = ReportParams.parse(null, null, "high", "Open", NOW);
        assertEquals(Severity.HIGH, p.severity());
        assertEquals(AlertStatus.OPEN, p.status());
    }

    @Test
    void rejectsFromAfterTo() {
        assertBadRequest("2026-12-12", "2026-12-01", null, null);
    }

    @Test
    void rejectsPeriodsLongerThan31Days() {
        assertBadRequest("2026-10-01", "2026-12-12", null, null);
    }

    @Test
    void acceptsExactly31Days() {
        ReportParams p = ReportParams.parse("2026-11-01T00:00:00Z", "2026-12-02T00:00:00Z", null, null, NOW);
        assertEquals(Instant.parse("2026-11-01T00:00:00Z"), p.from());
    }

    @Test
    void rejectsBadDates() {
        assertBadRequest("yesterday", null, null, null);
        assertBadRequest(null, "2026-13-45", null, null);
    }

    @Test
    void rejectsUnknownFilters() {
        assertBadRequest(null, null, "SCARY", null);
        assertBadRequest(null, null, null, "DONE");
    }
}