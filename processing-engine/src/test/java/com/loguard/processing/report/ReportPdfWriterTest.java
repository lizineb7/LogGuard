package com.loguard.processing.report;

import com.loguard.processing.entity.AlertStatus;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportPdfWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    private static ReportData.AlertRow alert(long id, String rule, String severity, String status, String source,
                                             String user) {
        return new ReportData.AlertRow(id, NOW.minusSeconds(id * 60), NOW.minusSeconds(id * 30), rule, severity, status,
                source, user, 12, rule + " " + source, "RESOLVED".equals(status) ? "admin" : null,
                null, "RESOLVED".equals(status) ? NOW.minusSeconds(id * 10) : null);
    }

    private static ReportData sample(int alertRows) {
        ReportData d = new ReportData();
        d.params = ReportParams.parse("2026-12-11", "2026-12-12", null, null, NOW);
        d.generatedBy = "analyst";
        d.generatedAt = NOW;
        d.totalAlerts = alertRows;
        d.openAlerts = 2;
        d.highestSeverity = alertRows == 0 ? null : "CRITICAL";
        d.highestSeverityCount = 1;
        d.highestSeverityOpen = 1;
        d.byStatus = List.of(new ReportData.Count("OPEN", 2), new ReportData.Count("RESOLVED", 0));
        d.bySeverity = List.of(new ReportData.Count("CRITICAL", 1));
        d.byRule = List.of(new ReportData.Count("BRUTE_FORCE", 2));
        d.totalLogs = 12345;
        d.requests = 2825;
        d.serverErrors = 79;
        d.topFailedIps = List.of(new ReportData.IpRow("203.0.113.66", 37, 1, 4L));
        d.failedIpCount = 3;
        d.logsByService = List.of(new ReportData.ServiceRow("auth-service", 5000, 2000, 10),
                new ReportData.ServiceRow("api-service", 4000, 825, 69));
        d.topEvents = List.of(new ReportData.Count("LOGIN_FAILED", 57));
        d.demoMarkers = 4;
        for (int i = 0; i < alertRows; i++) {
            ReportData.AlertRow a = new ReportData.AlertRow(i + 1, NOW.minusSeconds(i * 60L), NOW, "BRUTE_FORCE",
                    new String[]{"CRITICAL", "HIGH", "MEDIUM", "LOW"}[i % 4], "OPEN",
                    "203.0.113." + (i % 250), "admin", 5 + i, "Brute force from 203.0.113." + i,
                    i % 2 == 0 ? null : "analyst", null, null);
            d.alerts.add(a);
            d.alertTimes.add(new ReportData.AlertPoint(a.createdAt(), a.severity()));
        }
        d.stillOpen.addAll(d.alerts.subList(0, Math.min(2, d.alerts.size())));
        if (alertRows > 0) {
            d.incidents.add(new ReportData.Incident(d.alerts.get(0), NOW.minusSeconds(60), NOW,
                    List.of("11:59:00 LOGIN_FAILED  WARN ip=203.0.113.66 user=admin",
                            "11:59:01 LOGIN_SUCCESS INFO ip=203.0.113.66 user=admin"), 9, 1));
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
    void aLongPeriodStillDrawsTheChart() {
        ReportData d = sample(40);
        d.params = ReportParams.parse("2026-11-12", "2026-12-12", null, null, NOW);
        assertTrue(new String(new ReportPdfWriter().write(d), StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }

    @Test
    void strangeTextCannotBreakTheLayout() {
        ReportData d = sample(2);
        d.alerts.set(0, new ReportData.AlertRow(1, NOW, null, "BRUTE_FORCE", "CRITICAL", "OPEN", null, null, 5,
                "tab\there <script>alert(1)</script> 中文 \u0000 " + "x".repeat(5000), null, null, null));
        byte[] pdf = new ReportPdfWriter().write(d);
        assertTrue(new String(pdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }

    @Test
    void cleanReplacesControlAndNonLatinCharactersAndCutsLongText() {
        assertEquals("a b", ReportPdfWriter.clean("a\tb", 10));
        assertEquals("a?b", ReportPdfWriter.clean("a中b", 10));
        assertEquals("abc...", ReportPdfWriter.clean("abcdef", 3));
        assertEquals("-", ReportPdfWriter.clean(null, 10));
        assertEquals("-", ReportPdfWriter.clean("", 10));
    }

    // ------------------------------------------------------------ "Needs attention"

    @Test
    void needsAttentionNamesWhatIsStillOpen() {
        ReportData d = sample(0);
        d.totalAlerts = 9;
        d.openAlerts = 6;
        d.stillOpen = new ArrayList<>(List.of(
                alert(18, "SUSPICIOUS_LOGIN", "CRITICAL", "OPEN", "198.51.100.102", "admin"),
                alert(15, "SUSPICIOUS_LOGIN", "CRITICAL", "OPEN", "198.51.100.223", "admin"),
                alert(17, "BRUTE_FORCE", "HIGH", "OPEN", "203.0.113.179", "root"),
                alert(16, "BRUTE_FORCE", "HIGH", "OPEN", "192.0.2.208", "root"),
                alert(22, "ERROR_BURST", "MEDIUM", "OPEN", "api-service", null),
                alert(20, "LATENCY_SPIKE", "MEDIUM", "OPEN", "api-service", null)));
        d.blockedIps = Set.of("192.0.2.208");

        List<String> lines = ReportPdfWriter.attentionLines(d);
        assertEquals("6 alerts are still OPEN, 2 of them CRITICAL: #18 and #15.", lines.get(0));
        assertEquals("2 suspicious logins still OPEN (#18 and #15): wrong passwords, then the right one from the same IP. "
                + "Check the admin account and change its password.", lines.get(1));
        assertEquals("1 brute-force source still OPEN and not blocked (#17): candidates for an IP block "
                + "(\"Block this IP\" on the alert page). 1 other is already blocked.", lines.get(2));
        assertEquals("1 error burst still OPEN: #22 on api-service.", lines.get(3));
        assertEquals("1 latency spike still OPEN: #20 on api-service.", lines.get(4));
        assertEquals("api-service answers 8.4% of its HTTP requests with a server error (5xx).", lines.get(5));
        assertEquals(6, lines.size());
    }

    @Test
    void needsAttentionWhenNothingIsOpenOrTheStatusFilterHidesIt() {
        ReportData d = sample(0);
        d.logsByService = List.of();
        assertEquals(List.of("No alerts in this period."), ReportPdfWriter.attentionLines(d));

        d.totalAlerts = 4;
        d.openAlerts = 0;
        assertEquals(List.of("No alert is still OPEN: all 4 alerts of the period are acknowledged or resolved."),
                ReportPdfWriter.attentionLines(d));

        d.params = new ReportParams(d.params.from(), d.params.to(), null, AlertStatus.RESOLVED);
        assertTrue(ReportPdfWriter.attentionLines(d).get(0).startsWith("This report only covers RESOLVED alerts"));
    }

    @Test
    void manyIdsAreShortened() {
        List<ReportData.AlertRow> rows = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            rows.add(alert(i, "BRUTE_FORCE", "HIGH", "OPEN", "192.0.2." + i, null));
        }
        assertEquals("#1, #2, #3, #4, #5, #6, #7, #8 and 3 more", ReportPdfWriter.ids(rows));
        assertEquals("#1", ReportPdfWriter.ids(rows.subList(0, 1)));
    }

    @Test
    void highestSeverityLine() {
        ReportData d = sample(3);
        d.highestSeverityCount = 3;
        d.highestSeverityOpen = 2;
        assertEquals("3 critical alerts, 2 still open", ReportPdfWriter.highestSeverityLine(d));
        d.highestSeverity = null;
        assertEquals("no alerts", ReportPdfWriter.highestSeverityLine(d));
    }

    // ------------------------------------------------------------ incident texts

    @Test
    void whenSaysHowLongTheIncidentLasted() {
        ReportData.AlertRow a = alert(18, "SUSPICIOUS_LOGIN", "CRITICAL", "OPEN", "198.51.100.102", "admin");
        Instant t = Instant.parse("2026-12-13T01:50:02.100Z");
        assertEquals("2026-12-13 01:50:02, 12 events within 1 s",
                ReportPdfWriter.when(new ReportData.Incident(a, t, t.plusMillis(500), List.of(), 0, 1)));
        assertEquals("2026-12-13 01:50:02 to 01:50:05 (3 s), 12 events",
                ReportPdfWriter.when(new ReportData.Incident(a, t, t.plusSeconds(3), List.of(), 0, 1)));
        assertEquals("2026-12-13 01:50:02 to 2026-12-14 01:50:02 (1 d), 12 events",
                ReportPdfWriter.when(new ReportData.Incident(a, t, t.plus(Duration.ofDays(1)), List.of(), 0, 1)));
    }

    @Test
    void handlingSaysHowLongItTook() {
        Instant created = Instant.parse("2026-12-12T10:00:00Z");
        ReportData.AlertRow open = new ReportData.AlertRow(1, created, created, "BRUTE_FORCE", "HIGH", "OPEN",
                "1.2.3.4", null, 5, "t", null, null, null);
        assertEquals("OPEN for 2 h, not handled yet", ReportPdfWriter.handling(open, NOW));
        ReportData.AlertRow ack = new ReportData.AlertRow(1, created, created, "BRUTE_FORCE", "HIGH", "ACKNOWLEDGED",
                "1.2.3.4", null, 5, "t", "bob", created.plusSeconds(240), null);
        assertEquals("acknowledged by bob after 4 min, not resolved yet", ReportPdfWriter.handling(ack, NOW));
        ReportData.AlertRow done = new ReportData.AlertRow(1, created, created, "BRUTE_FORCE", "HIGH", "RESOLVED",
                "1.2.3.4", null, 5, "t", "admin", created.plusSeconds(60), created.plusSeconds(12 * 60));
        assertEquals("resolved after 12 min, handled by admin", ReportPdfWriter.handling(done, NOW));
    }

    @Test
    void meaningDependsOnTheRuleAndTheUsersTried() {
        ReportData.AlertRow brute = alert(17, "BRUTE_FORCE", "HIGH", "OPEN", "203.0.113.179", "root");
        assertTrue(ReportPdfWriter.meaning(new ReportData.Incident(brute, NOW, NOW, List.of(), 12, 12))
                .startsWith("12 different user names from one IP: credential stuffing"));
        assertEquals("Many wrong passwords for one account from one IP: brute force.",
                ReportPdfWriter.meaning(new ReportData.Incident(brute, NOW, NOW, List.of(), 11, 1)));
        ReportData.AlertRow login = alert(18, "SUSPICIOUS_LOGIN", "CRITICAL", "OPEN", "198.51.100.102", "admin");
        assertTrue(ReportPdfWriter.meaning(new ReportData.Incident(login, NOW, NOW, List.of(), 5, 1))
                .endsWith("the admin account may be compromised."));
    }

    @Test
    void moreLineCountsTheLinesNotShown() {
        ReportData.AlertRow brute = alert(17, "BRUTE_FORCE", "HIGH", "OPEN", "203.0.113.179", "root");
        assertEquals("... 7 more login events", ReportPdfWriter.moreLine(
                new ReportData.Incident(brute, NOW, NOW, List.of("a", "b", "c", "d", "e"), 12, 12)));
        assertNull(ReportPdfWriter.moreLine(new ReportData.Incident(brute, NOW, NOW, List.of("a"), 1, 1)));
        ReportData.AlertRow slow = alert(20, "LATENCY_SPIKE", "MEDIUM", "OPEN", "api-service", null);
        assertEquals("... 1 more matching log line (faster ones)", ReportPdfWriter.moreLine(
                new ReportData.Incident(slow, NOW, NOW, List.of("a"), 2, 0)));
    }

    @Test
    void durationsAndPeriodLabels() {
        assertEquals("45 s", ReportPdfWriter.duration(Duration.ofSeconds(45)));
        assertEquals("2 min 5 s", ReportPdfWriter.duration(Duration.ofSeconds(125)));
        assertEquals("12 min", ReportPdfWriter.duration(Duration.ofMinutes(12)));
        assertEquals("18 h 29 min", ReportPdfWriter.duration(Duration.ofMinutes(18 * 60 + 29)));
        assertEquals("2 d 3 h", ReportPdfWriter.duration(Duration.ofHours(51)));

        Instant to = Instant.parse("2026-12-13T20:19:20Z");
        assertEquals("last 24 hours", ReportPdfWriter.periodLabel(to.minus(Duration.ofHours(24)), to, to.plusSeconds(3)));
        assertEquals("7 days", ReportPdfWriter.periodLabel(to.minus(Duration.ofDays(7)), to, to.plus(Duration.ofDays(2))));
        assertEquals("6 hours", ReportPdfWriter.periodLabel(to.minus(Duration.ofHours(6)), to, null));
    }

    // ------------------------------------------------------------ chart

    @Test
    void bucketsStartOnTheHourAndCountBySeverity() {
        Instant from = Instant.parse("2026-12-12T20:19:20Z");
        Instant to = Instant.parse("2026-12-13T20:19:20Z");
        ReportPdfWriter.Buckets b = ReportPdfWriter.buckets(List.of(
                new ReportData.AlertPoint(Instant.parse("2026-12-12T21:48:11Z"), "HIGH"),
                new ReportData.AlertPoint(Instant.parse("2026-12-12T21:49:41Z"), "MEDIUM"),
                new ReportData.AlertPoint(Instant.parse("2026-12-13T01:50:02Z"), "CRITICAL"),
                new ReportData.AlertPoint(Instant.parse("2026-12-14T00:00:00Z"), "CRITICAL")), from, to);
        assertEquals(Instant.parse("2026-12-12T20:00:00Z"), b.start());
        assertEquals(Duration.ofHours(1), b.step());
        assertEquals(25, b.counts().length);
        assertArrayEquals(new int[]{0, 1, 1, 0}, b.counts()[1]);   // 21h: LOW, MEDIUM, HIGH, CRITICAL
        assertArrayEquals(new int[]{0, 0, 0, 1}, b.counts()[5]);   // 01h
        assertEquals("Alerts per hour", b.title());
    }

    @Test
    void longPeriodsUseBiggerSlots() {
        Instant to = Instant.parse("2026-12-13T20:19:20Z");
        assertEquals(Duration.ofHours(6), ReportPdfWriter.buckets(List.of(), to.minus(Duration.ofDays(7)), to).step());
        ReportPdfWriter.Buckets month = ReportPdfWriter.buckets(List.of(), to.minus(Duration.ofDays(31)), to);
        assertEquals(Duration.ofDays(1), month.step());
        assertEquals(32, month.counts().length);
    }

    @Test
    void gridStepsAreRoundNumbers() {
        assertEquals(1, ReportPdfWriter.niceStep(0));
        assertEquals(1, ReportPdfWriter.niceStep(4));
        assertEquals(2, ReportPdfWriter.niceStep(6));
        assertEquals(5, ReportPdfWriter.niceStep(17));
        assertEquals(50, ReportPdfWriter.niceStep(180));
    }
}
