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
import java.util.HashSet;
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
    static final int MAX_OPEN_ROWS = 500;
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
        collectAlertTimes(d, p);
        collectAlertRows(d, p);
        collectStillOpen(d, p);
        linkIpsToAlerts(d, p);
        collectBlockedIps(d);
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
                d.highestSeverityCount = c.count();
                break;
            }
        }
        if (d.highestSeverity != null && openIncluded(p)) {
            TypedQuery<Long> q = em.createQuery(filtered("select count(a) from Alert a", p)
                    + " and a.severity = :hs and a.status = :open", Long.class);
            bind(q, p);
            q.setParameter("hs", Severity.valueOf(d.highestSeverity));
            q.setParameter("open", AlertStatus.OPEN);
            d.highestSeverityOpen = q.getSingleResult();
        }
    }

    /** "select <expr>, count(a) from ... group by <expr>" with the report's period and filters. */
    private Map<String, Long> countBy(String expr, String from, ReportParams p) {
        TypedQuery<Object[]> q = em.createQuery(
                filtered("select " + expr + ", count(a) from " + from, p) + " group by " + expr, Object[].class);
        bind(q, p);
        Map<String, Long> out = new HashMap<>();
        for (Object[] row : q.getResultList()) {
            out.put(((Enum<?>) row[0]).name(), ((Number) row[1]).longValue());
        }
        return out;
    }

    /** Creation time and severity of every alert, for the "alerts per hour" chart. */
    private void collectAlertTimes(ReportData d, ReportParams p) {
        TypedQuery<Object[]> q = em.createQuery(
                filtered("select a.createdAt, a.severity from Alert a", p), Object[].class);
        bind(q, p);
        for (Object[] row : q.getResultList()) {
            d.alertTimes.add(new ReportData.AlertPoint((Instant) row[0], ((Enum<?>) row[1]).name()));
        }
    }

    private void collectAlertRows(ReportData d, ReportParams p) {
        List<Alert> rows = alertsQuery(p, p.severity()).setMaxResults(MAX_ALERT_ROWS + 1).getResultList();
        d.alertsTruncated = rows.size() > MAX_ALERT_ROWS;
        for (Alert a : rows.subList(0, Math.min(rows.size(), MAX_ALERT_ROWS))) {
            d.alerts.add(row(a));
        }
    }

    /** Every alert of the period that is still OPEN, for the "Needs attention" box. */
    private void collectStillOpen(ReportData d, ReportParams p) {
        if (!openIncluded(p)) {
            return;
        }
        TypedQuery<Alert> q = em.createQuery(filtered("select a from Alert a join fetch a.rule", p)
                + " and a.status = :open order by a.createdAt desc, a.id desc", Alert.class);
        bind(q, p);
        q.setParameter("open", AlertStatus.OPEN);
        for (Alert a : q.setMaxResults(MAX_OPEN_ROWS).getResultList()) {
            d.stillOpen.add(row(a));
        }
    }

    /** The "Alert" column of the failed-login table: the newest alert of the period for each IP. */
    private void linkIpsToAlerts(ReportData d, ReportParams p) {
        if (d.topFailedIps.isEmpty()) {
            return;
        }
        List<String> ips = d.topFailedIps.stream().map(ReportData.IpRow::ip).toList();
        TypedQuery<Object[]> q = em.createQuery("select a.sourceIp, max(a.id) from Alert a"
                + " where a.sourceIp in :ips and a.createdAt >= :from and a.createdAt < :to"
                + " group by a.sourceIp", Object[].class);
        q.setParameter("ips", ips);
        q.setParameter("from", p.from());
        q.setParameter("to", p.to());
        Map<String, Long> newest = new HashMap<>();
        for (Object[] row : q.getResultList()) {
            newest.put((String) row[0], ((Number) row[1]).longValue());
        }
        List<ReportData.IpRow> linked = new ArrayList<>();
        for (ReportData.IpRow r : d.topFailedIps) {
            linked.add(new ReportData.IpRow(r.ip(), r.failed(), r.users(), newest.get(r.ip())));
        }
        d.topFailedIps = linked;
    }

    /** IPs on the block list ("Block this IP"), so "Needs attention" does not suggest blocking them again. */
    private void collectBlockedIps(ReportData d) {
        d.blockedIps = new HashSet<>(em.createQuery("select b.ip from BlockedIp b", String.class).getResultList());
    }

    /** Newest first. onlySeverity = null means "any severity"; the status filter is always applied. */
    private TypedQuery<Alert> alertsQuery(ReportParams p, Severity onlySeverity) {
        ReportParams q0 = new ReportParams(p.from(), p.to(), onlySeverity, p.status());
        TypedQuery<Alert> q = em.createQuery(filtered("select a from Alert a join fetch a.rule", q0)
                + " order by a.createdAt desc, a.id desc", Alert.class);
        bind(q, q0);
        return q;
    }

    /** The query with the period and the filters of the report ("where ..." without order or group). */
    private static String filtered(String select, ReportParams p) {
        StringBuilder jpql = new StringBuilder(select).append(" where a.createdAt >= :from and a.createdAt < :to");
        if (p.severity() != null) {
            jpql.append(" and a.severity = :sev");
        }
        if (p.status() != null) {
            jpql.append(" and a.status = :st");
        }
        return jpql.toString();
    }

    private static void bind(TypedQuery<?> q, ReportParams p) {
        q.setParameter("from", p.from());
        q.setParameter("to", p.to());
        if (p.severity() != null) {
            q.setParameter("sev", p.severity());
        }
        if (p.status() != null) {
            q.setParameter("st", p.status());
        }
    }

    /** False when the status filter keeps only ACKNOWLEDGED or RESOLVED alerts. */
    private static boolean openIncluded(ReportParams p) {
        return p.status() == null || p.status() == AlertStatus.OPEN;
    }

    static ReportData.AlertRow row(Alert a) {
        String source = a.getSourceIp() != null && !a.getSourceIp().isBlank() ? a.getSourceIp() : a.getService();
        return new ReportData.AlertRow(a.getId(), a.getCreatedAt(), a.getLastSeen(), a.getRule().getType().name(),
                a.getSeverity().name(), a.getStatus().name(), source, a.getUsername(), a.getEventCount(),
                a.getTitle(), a.getAcknowledgedBy(), a.getAcknowledgedAt(), a.getResolvedAt());
    }

    // ------------------------------------------------------------ incident highlights

    /** The 5 most severe alerts (newest first inside a severity), each with the log lines that explain it. */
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
            ReportQueries.IncidentLogs logs = relatedLogs(a, start, end);
            d.incidents.add(new ReportData.Incident(row(a), start, end, logs.lines(), logs.total(), logs.users()));
        }
    }

    /** A failure here must not spoil the whole report: that incident just shows a note. */
    private ReportQueries.IncidentLogs relatedLogs(Alert a, Instant start, Instant end) {
        String rule = a.getRule().getType().name();
        try {
            String body = ReportQueries.incidentLogsBody(rule, a.getSourceIp(), a.getService(), start, end,
                    INCIDENT_LOG_LINES);
            return ReportQueries.parseIncidentLogs(rule, esSearch(body));
        } catch (ReportException e) {
            return new ReportQueries.IncidentLogs(List.of("(related log lines are not available)"), 0, 0);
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
