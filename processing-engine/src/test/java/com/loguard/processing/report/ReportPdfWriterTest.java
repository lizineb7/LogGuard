package com.loguard.processing.report;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportPdfWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    private static ReportData sample(int alertRows) {
        ReportData d = new ReportData();
        d.params = ReportParams.parse("2026-12-11", "2026-12-12", null, null, NOW);
        d.generatedBy = "analyst";
        d.generatedAt = NOW;
        d.totalAlerts = alertRows;
        d.openAlerts = 2;
        d.highestSeverity = alertRows == 0 ? null : "CRITICAL";
        d.byStatus = List.of(new ReportData.Count("OPEN", 2), new ReportData.Count("RESOLVED", 0));
        d.bySeverity = List.of(new ReportData.Count("CRITICAL", 1));
        d.byRule = List.of(new ReportData.Count("BRUTE_FORCE", 2));
        d.totalLogs = 12345;
        d.requests = 2825;
        d.serverErrors = 79;
        d.topFailedIps = List.of(new ReportData.Count("203.0.113.66", 37));
        d.logsByService = List.of(new ReportData.Count("auth-service", 5000));
        d.topEvents = List.of(new ReportData.Count("LOGIN_FAILED", 57));
        for (int i = 0; i < alertRows; i++) {
            d.alerts.add(new ReportData.AlertRow(i + 1, NOW.minusSeconds(i * 60L), "BRUTE_FORCE",
                    new String[]{"CRITICAL", "HIGH", "MEDIUM", "LOW"}[i % 4], "OPEN",
                    "203.0.113." + (i % 250), 5 + i, "Brute force from 203.0.113." + i, i % 2 == 0 ? null : "analyst"));
        }
        if (alertRows > 0) {
            d.incidents.add(new ReportData.Incident(d.alerts.get(0), NOW.minusSeconds(60), NOW,
                    List.of("2026-12-12 11:59:00 LOGIN_FAILED WARN ip=203.0.113.66 user=admin")));
        }
        return d;
    }

    private static int pageCount(byte[] pdf) {
        Matcher m = Pattern.compile("/Type\\s*/Page(?![s\\w])").matcher(new String(pdf, StandardCharsets.ISO_8859_1));
        int pages = 0;
        while (m.find()) {
            pages++;
        }
        return pages;
    }

    @Test
    void producesARealPdf() {
        byte[] pdf = new ReportPdfWriter().write(sample(3));
        String text = new String(pdf, StandardCharsets.ISO_8859_1);
        assertTrue(text.startsWith("%PDF-"), "must start with the PDF header");
        assertTrue(text.trim().endsWith("%%EOF"), "must end with the PDF trailer");
        assertTrue(pdf.length > 1500);
    }

    @Test
    void anEmptyReportStillWorks() {
        byte[] pdf = new ReportPdfWriter().write(sample(0));
        assertTrue(new String(pdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }

    @Test
    void aFullTableSpansSeveralPages() {
        ReportData d = sample(200);
        d.alertsTruncated = true;
        d.totalAlerts = 340;
        assertTrue(pageCount(new ReportPdfWriter().write(d)) >= 3);
    }

    @Test
    void strangeTextCannotBreakTheLayout() {
        ReportData d = sample(2);
        d.alerts.set(0, new ReportData.AlertRow(1, NOW, "BRUTE_FORCE", "CRITICAL", "OPEN", null, 5,
                "tab\there <script>alert(1)</script> \u4e2d\u6587 \u0000 " + "x".repeat(5000), null));
        byte[] pdf = new ReportPdfWriter().write(d);
        assertTrue(new String(pdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }

    @Test
    void cleanReplacesControlAndNonLatinCharactersAndCutsLongText() {
        assertEquals("a b", ReportPdfWriter.clean("a\tb", 10));
        assertEquals("a?b", ReportPdfWriter.clean("a\u4e2db", 10));
        assertEquals("abc...", ReportPdfWriter.clean("abcdef", 3));
        assertEquals("-", ReportPdfWriter.clean(null, 10));
        assertEquals("-", ReportPdfWriter.clean("", 10));
    }
}