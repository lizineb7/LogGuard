package com.loguard.processing.report;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Everything the PDF needs, collected before the PDF starts. A plain data holder. */
public class ReportData {

    public record Count(String key, long count) {
    }

    public record AlertRow(long id, Instant createdAt, String rule, String severity, String status,
                           String source, int eventCount, String title, String acknowledgedBy) {
    }

    public record Incident(AlertRow alert, Instant windowStart, Instant windowEnd, List<String> logLines) {
    }

    public ReportParams params;
    public String generatedBy;
    public Instant generatedAt;

    // alerts (PostgreSQL)
    public long totalAlerts;
    public long openAlerts;
    public String highestSeverity;
    public List<Count> byStatus = new ArrayList<>();
    public List<Count> bySeverity = new ArrayList<>();
    public List<Count> byRule = new ArrayList<>();
    public List<AlertRow> alerts = new ArrayList<>();
    public boolean alertsTruncated;
    public List<Incident> incidents = new ArrayList<>();

    // logs (Elasticsearch)
    public long totalLogs;
    public long requests;
    public long serverErrors;
    public List<Count> topFailedIps = new ArrayList<>();
    public List<Count> logsByService = new ArrayList<>();
    public List<Count> topEvents = new ArrayList<>();

    /** HTTP error rate in percent: server errors (5xx) divided by HTTP requests. */
    public double errorRatePercent() {
        return requests == 0 ? 0.0 : 100.0 * serverErrors / requests;
    }
}