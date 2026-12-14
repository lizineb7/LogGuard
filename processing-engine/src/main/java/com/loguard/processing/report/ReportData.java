package com.loguard.processing.report;

import com.loguard.common.IpAddresses;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Everything the PDF needs, collected before the PDF starts. A plain data holder. */
public class ReportData {

    public record Count(String key, long count) {
    }

    /**
     * One alert of the period. lastSeen: the last firing added to it (de-duplication).
     * acknowledgedAt / resolvedAt: when it was handled, for "Resolved by admin after 12 min".
     */
    public record AlertRow(long id, Instant createdAt, Instant lastSeen, String rule, String severity, String status,
                           String source, String username, int eventCount, String title, String acknowledgedBy,
                           Instant acknowledgedAt, Instant resolvedAt) {
    }

    /** Alert creation time and severity, for the "alerts per hour" chart (every alert of the period). */
    public record AlertPoint(Instant createdAt, String severity) {
    }

    /**
     * A source IP with failed logins. users = how many different user names it tried (1 = brute force,
     * many = credential stuffing); alertId = its newest alert in the period, or null.
     */
    public record IpRow(String ip, long failed, long users, Long alertId) {
    }

    /** Logs of one service, and its HTTP requests and 5xx answers (for its own error rate). */
    public record ServiceRow(String service, long logs, long requests, long serverErrors) {
        public double errorRatePercent() {
            return requests == 0 ? 0.0 : 100.0 * serverErrors / requests;
        }
    }

    /**
     * One of the most severe alerts, with the log lines that explain it.
     * matchingLines = how many log lines match in total (the PDF shows a few and says "... N more");
     * distinctUsers = different user names in those lines (tells brute force from credential stuffing).
     */
    public record Incident(AlertRow alert, Instant windowStart, Instant windowEnd, List<String> logLines,
                           long matchingLines, long distinctUsers) {
    }

    public ReportParams params;
    public String generatedBy;
    public Instant generatedAt;

    // alerts (PostgreSQL)
    public long totalAlerts;
    public long openAlerts;
    public String highestSeverity;
    /** alerts of the highest severity, and how many of them are still OPEN */
    public long highestSeverityCount;
    public long highestSeverityOpen;
    public List<Count> byStatus = new ArrayList<>();
    public List<Count> bySeverity = new ArrayList<>();
    public List<Count> byRule = new ArrayList<>();
    public List<AlertPoint> alertTimes = new ArrayList<>();
    public List<AlertRow> alerts = new ArrayList<>();
    public boolean alertsTruncated;
    public List<Incident> incidents = new ArrayList<>();
    /** every alert of the period still OPEN (newest first), for the "Needs attention" box */
    public List<AlertRow> stillOpen = new ArrayList<>();
    /** the block list ("Block this IP"), canonical IPs */
    public Set<String> blockedIps = new HashSet<>();

    // logs (Elasticsearch)
    public long totalLogs;
    public long requests;
    public long serverErrors;
    public List<IpRow> topFailedIps = new ArrayList<>();
    /** how many different IPs had failed logins (the table shows the top 10) */
    public long failedIpCount;
    public List<ServiceRow> logsByService = new ArrayList<>();
    /** top event types, without the demo markers SIM_* */
    public List<Count> topEvents = new ArrayList<>();
    /** SIM_INCIDENT_STARTED / _ENDED events left out of topEvents */
    public long demoMarkers;

    /** True when ip is on the block list (compared in the canonical form of IpAddresses). */
    public boolean isBlocked(String ip) {
        String canonical = IpAddresses.normalize(ip);
        return canonical != null && blockedIps.contains(canonical);
    }

    /** HTTP error rate in percent: server errors (5xx) divided by HTTP requests. */
    public double errorRatePercent() {
        return requests == 0 ? 0.0 : 100.0 * serverErrors / requests;
    }
}
