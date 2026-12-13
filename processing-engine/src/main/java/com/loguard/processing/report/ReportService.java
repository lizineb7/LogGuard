package com.loguard.processing.report;

import com.loguard.processing.entity.Alert;
import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.Severity;
import com.loguard.processing.index.EsClient;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Collects everything the report needs, BEFORE any PDF byte is written:
 * alert numbers and rows from PostgreSQL, log numbers from Elasticsearch.
 * If Elasticsearch is down this throws ReportException(503), so the caller gets a clean JSON error.
 */
@Stateless
public class ReportService {

    static final String LOG_INDEX = "logs-*";
    static final int MAX_ALERT_ROWS = 200;
    static final int INCIDENT_COUNT = 5;
    static final int INCIDENT_LOG_LINES = 5;

    private static final Logger LOG = Logger.getLogger(ReportService.class.getName());

    @PersistenceContext(unitName = "loguardPU")
    private EntityManager em;

    @Inject
    private EsClient es;

    public ReportData collect(ReportParams p, String generatedBy) {
        ReportData d = new ReportData();
        d.params = p;
        d.generatedBy = generatedBy;
        d.generatedAt = Instant.now();

        // Elasticsearch first: if it is down we stop before doing any database work.
        ReportQueries.applyStats(esSearch(ReportQueries.statsBody(p.from(), p.to())), d);

        collectAlertCounts(d, p);
        collectAlertRows(d, p);
        collectIncidents(d, p);
        return d;
    }

    // ------------------------------------------------------------ alerts (PostgreSQL)

    private void collectAlertCounts(ReportData d, ReportParams p) {
        Map<String, Long> status = countBy("a.status", "Alert a", p);
        for (AlertStatus s : AlertStatus.values()) {
            d.byStatus.add(new ReportData.Count(s.name(), status.getOrDefault(s.name(), 0L)));
        }
        Map<String, Long> severity = countBy("a.severity", "Alert a", p);
        Severity[] levels = Severity.values();            // declared LOW ... CRITICAL
        for (int i = levels.length - 1; i >= 0; i--) {    // shown CRITICAL first
            d.bySeverity.add(new ReportData.Count(levels[i].name(), severity.getOrDefault(levels[i].name(), 0L)));
        }
        Map<String, Long> rules = countBy("r.type", "Alert a join a.rule r", p);
        rules.entrySet().stream()
                .sorted((x, y) -> Long.compare(y.getValue(), x.getValue()))
                .forEach(e -> d.byRule.add(new ReportData.Count(e.getKey(), e.getValue())));

        d.totalAlerts = d.byStatus.stream().mapToLong(ReportData.Count::count).sum();
        d.openAlerts = status.getOrDefault(AlertStatus.OPEN.name(), 0L);
        for (ReportData.Count c : d.bySeverity) {         // first non-zero, CRITICAL downwards
            if (c.count() > 0) {
                d.highestSeverity = c.key();
                break;
            }
        }
    }

    /** "select <expr>, count(a) from ... group by <expr>" with the report's period and filters. */
    private Map<String, Long> countBy(String expr, String from, ReportParams p) {
        StringBuilder jpql = new StringBuilder("select ").append(expr).append(", count(a) from ").append(from)
                .append(" where a.createdAt >= :from and a.createdAt < :to");
        if (p.severity() != null) {
            jpql.append(" and a.severity = :sev");
        }
        if (p.status() != null) {
            jpql.append(" and a.status = :st");
        }
        jpql.append(" group by ").append(expr);
        TypedQuery<Object[]> q = em.createQuery(jpql.toString(), Object[].class);
        q.setParameter("from", p.from());
        q.setParameter("to", p.to());
        if (p.severity() != null) {
            q.setParameter("sev", p.severity());
        }
        if (p.status() != null) {
            q.setParameter("st", p.status());
        }
        Map<String, Long> out = new HashMap<>();
        for (Object[] row : q.getResultList()) {
            out.put(((Enum<?>) row[0]).name(), ((Number) row[1]).longValue());
        }
        return out;
    }

    private void collectAlertRows(ReportData d, ReportParams p) {
        List<Alert> rows = alertsQuery(p, p.severity()).setMaxResults(MAX_ALERT_ROWS + 1).getResultList();
        d.alertsTruncated = rows.size() > MAX_ALERT_ROWS;
        for (Alert a : rows.subList(0, Math.min(rows.size(), MAX_ALERT_ROWS))) {
            d.alerts.add(row(a));
        }
    }

    /** Newest first. onlySeverity = null means "any severity"; the status filter is always applied. */
    private TypedQuery<Alert> alertsQuery(ReportParams p, Severity onlySeverity) {
        StringBuilder jpql = new StringBuilder(
                "select a from Alert a join fetch a.rule where a.createdAt >= :from and a.createdAt < :to");
        if (onlySeverity != null) {
            jpql.append(" and a.severity = :sev");
        }
        if (p.status() != null) {
            jpql.append(" and a.status = :st");
        }
        jpql.append(" order by a.createdAt desc, a.id desc");
        TypedQuery<Alert> q = em.createQuery(jpql.toString(), Alert.class);
        q.setParameter("from", p.from());
        q.setParameter("to", p.to());
        if (onlySeverity != null) {
            q.setParameter("sev", onlySeverity);
        }
        if (p.status() != null) {
            q.setParameter("st", p.status());
        }
        return q;
    }

    private static ReportData.AlertRow row(Alert a) {
        String source = a.getSourceIp() != null && !a.getSourceIp().isBlank() ? a.getSourceIp() : a.getService();
        return new ReportData.AlertRow(a.getId(), a.getCreatedAt(), a.getRule().getType().name(),
                a.getSeverity().name(), a.getStatus().name(), source, a.getEventCount(),
                a.getTitle(), a.getAcknowledgedBy());
    }

    // ------------------------------------------------------------ incident highlights

    /** The 5 most severe alerts (newest first inside a severity), each with a few related log lines. */
    private void collectIncidents(ReportData d, ReportParams p) {
        List<Severity> order = new ArrayList<>();
        if (p.severity() != null) {
            order.add(p.severity());
        } else {
            Severity[] levels = Severity.values();
            for (int i = levels.length - 1; i >= 0; i--) {
                order.add(levels[i]);
            }
        }
        List<Alert> top = new ArrayList<>();
        for (Severity s : order) {
            int missing = INCIDENT_COUNT - top.size();
            if (missing <= 0) {
                break;
            }
            top.addAll(alertsQuery(p, s).setMaxResults(missing).getResultList());
        }
        for (Alert a : top) {
            Instant createdAt = a.getCreatedAt();
            Instant start = a.getWindowStart() != null ? a.getWindowStart() : createdAt.minus(Duration.ofMinutes(1));
            Instant end = a.getWindowEnd() != null ? a.getWindowEnd() : createdAt;
            if (end.isBefore(start)) {
                Instant swap = start;
                start = end;
                end = swap;
            }
            d.incidents.add(new ReportData.Incident(row(a), start, end, relatedLogs(a, start, end)));
        }
    }

    /** A failure here must not spoil the whole report: that incident just shows a note. */
    private List<String> relatedLogs(Alert a, Instant start, Instant end) {
        try {
            String body = ReportQueries.incidentLogsBody(a.getSourceIp(), a.getService(), start, end, INCIDENT_LOG_LINES);
            return ReportQueries.parseLogLines(esSearch(body));
        } catch (ReportException e) {
            return List.of("(related log lines are not available)");
        }
    }

    // ------------------------------------------------------------ Elasticsearch

    /** The only place that calls EsClient: if its method is named differently in your code, change it here. */
    private String esSearch(String body) {
        String json;
        try {
            json = es.search(LOG_INDEX, body);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Report: the Elasticsearch search failed: {0}", e.toString());
            throw new ReportException(503, "search_unavailable",
                    "Log search is not available right now, please try again in a moment");
        }
        if (json == null || json.isBlank()) {
            throw new ReportException(503, "search_unavailable",
                    "Log search is not available right now, please try again in a moment");
        }
        return json;
    }
}