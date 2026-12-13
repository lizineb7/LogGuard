package com.loguard.processing.alert;

import com.loguard.processing.api.ApiException;
import com.loguard.processing.entity.Alert;
import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.Rule;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import com.loguard.processing.rules.AlertCandidate;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Saves alerts in PostgreSQL (guide 11.4), with de-duplication (guide 11.3).
 *
 * REQUIRES_NEW: each call runs in its OWN transaction, separate from the MDB's transaction that
 * delivered the log message. If the database fails, only this small transaction rolls back and the caller
 * gets an exception it can catch; the log message is NOT redelivered (which would index it again in
 * Elasticsearch and run the rules again).
 *
 * The CDI event AlertRaised is fired by RuleEngine AFTER this method returned, i.e. after the commit,
 * so an email is never sent for an alert that was rolled back.
 *
 * Security (guide 12.3): the methods used by the REST API need the role ANALYST or ADMIN (@RolesAllowed on the
 * class). record() is @PermitAll because the rule engine calls it with no logged-in user.
 */
@Stateless
@RolesAllowed({"ANALYST", "ADMIN"})
public class AlertService {

    private static final Logger LOG = Logger.getLogger(AlertService.class.getName());

    @PersistenceContext(unitName = "loguardPU")
    EntityManager em;

    /**
     * Records one firing of a rule.
     * <ul>
     *   <li>An OPEN alert already exists for this rule and key: it is updated (eventCount + 1, lastSeen,
     *       windowEnd, details). One attack = one alert, not 45.</li>
     *   <li>Otherwise, if {@code mayCreate} (cooldown over): a new OPEN alert is saved.</li>
     *   <li>Otherwise (cooldown still running): nothing.</li>
     * </ul>
     *
     * @return the data of the NEW alert, or empty if an existing alert was updated or nothing was done
     */
    @PermitAll
    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public Optional<AlertRaised> record(Rule rule, AlertCandidate candidate, Instant eventTime, boolean mayCreate) {
        Alert open = findOpen(rule, candidate.key());
        if (open != null) {
            open.setEventCount(open.getEventCount() + 1);
            open.setLastSeen(latest(open.getLastSeen(), eventTime));
            open.setWindowEnd(latest(open.getWindowEnd(), candidate.windowEnd()));
            open.setDetails(candidate.details());
            return Optional.empty();
        }
        if (!mayCreate) {
            return Optional.empty();
        }

        Alert alert = new Alert();
        // the Rule given by RuleEngine was loaded earlier (detached): link it by id only
        alert.setRule(em.getReference(Rule.class, rule.getId()));
        alert.setAlertKey(candidate.key());
        alert.setSeverity(candidate.severity());
        alert.setStatus(AlertStatus.OPEN);
        alert.setTitle(candidate.title());
        alert.setDetails(candidate.details());
        alert.setSourceIp(candidate.sourceIp());
        alert.setUsername(candidate.username());
        alert.setService(candidate.service());
        alert.setEventCount(candidate.eventCount());
        alert.setWindowStart(candidate.windowStart());
        alert.setWindowEnd(candidate.windowEnd());
        alert.setCreatedAt(eventTime);
        alert.setLastSeen(eventTime);

        em.persist(alert);
        em.flush();   // the INSERT runs now, so the generated id is known for the email link
        LOG.info(() -> "Alert #" + alert.getId() + " created [" + candidate.ruleType() + "]: " + candidate.title()
                + " (count=" + candidate.eventCount() + ")");
        return Optional.of(AlertRaised.of(alert, candidate.ruleType()));
    }

    // ------------------------------------------------------------------ REST API (ANALYST, ADMIN)

    /** GET /api/alerts: newest first, filtered, one page (page starts at 0). */
    public AlertPage list(AlertFilter filter, int page, int size) {
        StringBuilder where = new StringBuilder(" where 1 = 1");
        Map<String, Object> params = new HashMap<>();
        if (filter.status() != null) {
            where.append(" and a.status = :status");
            params.put("status", filter.status());
        }
        if (filter.severity() != null) {
            where.append(" and a.severity = :severity");
            params.put("severity", filter.severity());
        }
        if (filter.rule() != null) {
            where.append(" and a.rule.type = :rule");
            params.put("rule", filter.rule());
        }
        if (filter.from() != null) {
            where.append(" and a.createdAt >= :from");
            params.put("from", filter.from());
        }
        if (filter.to() != null) {
            where.append(" and a.createdAt <= :to");
            params.put("to", filter.to());
        }
        if (filter.service() != null) {
            where.append(" and a.service = :service");
            params.put("service", filter.service());
        }

        TypedQuery<Long> count = em.createQuery("select count(a) from Alert a" + where, Long.class);
        TypedQuery<Alert> items = em.createQuery(
                "select a from Alert a join fetch a.rule" + where + " order by a.createdAt desc, a.id desc", Alert.class);
        params.forEach((name, value) -> {
            count.setParameter(name, value);
            items.setParameter(name, value);
        });
        List<AlertView> views = items.setFirstResult(page * size).setMaxResults(size)
                .getResultList().stream().map(AlertView::of).toList();
        return new AlertPage(views, page, size, count.getSingleResult());
    }

    /** GET /api/alerts/{id} */
    public AlertView find(long id) {
        return AlertView.of(load(id));
    }

    /** PATCH /api/alerts/{id}: acknowledge or resolve. caller = the logged-in user, saved as acknowledgedBy. */
    public AlertView changeStatus(long id, AlertStatus target, String caller) {
        Alert alert = load(id);
        checkTransition(alert.getStatus(), target);
        Instant now = Instant.now();
        if (target == AlertStatus.ACKNOWLEDGED && alert.getStatus() == AlertStatus.OPEN) {
            alert.setAcknowledgedBy(caller);
            alert.setAcknowledgedAt(now);
        }
        if (target == AlertStatus.RESOLVED && alert.getStatus() != AlertStatus.RESOLVED) {
            if (alert.getAcknowledgedBy() == null) {   // resolved directly: still record who handled it
                alert.setAcknowledgedBy(caller);
                alert.setAcknowledgedAt(now);
            }
            alert.setResolvedAt(now);
        }
        alert.setStatus(target);
        LOG.info(() -> "Alert #" + id + " -> " + target + " by " + caller);
        return AlertView.of(alert);
    }

    /**
     * Allowed: OPEN -> ACKNOWLEDGED -> RESOLVED, or OPEN -> RESOLVED. Same status again does nothing.
     * Not allowed: back to OPEN, or RESOLVED -> ACKNOWLEDGED (400).
     */
    static void checkTransition(AlertStatus from, AlertStatus to) {
        if (to == null) {
            throw ApiException.badRequest("Field 'status' is required (ACKNOWLEDGED or RESOLVED)");
        }
        if (to == from) {
            return;
        }
        if (to == AlertStatus.OPEN || from == AlertStatus.RESOLVED) {
            throw ApiException.badRequest("An alert cannot go from " + from + " to " + to);
        }
    }

    /** For /api/stats/summary: OPEN alerts per severity (every severity present, 0 if none). */
    public Map<Severity, Long> countOpenBySeverity() {
        return countOpenBySeverity(null);
    }

    /** Same, for one service only (null = all services). */
    public Map<Severity, Long> countOpenBySeverity(String service) {
        Map<Severity, Long> counts = new EnumMap<>(Severity.class);
        for (Severity s : Severity.values()) {
            counts.put(s, 0L);
        }
        TypedQuery<Object[]> query = em.createQuery(
                "select a.severity, count(a) from Alert a where a.status = :open" + serviceClause(service)
                        + " group by a.severity", Object[].class)
                .setParameter("open", AlertStatus.OPEN);
        List<Object[]> rows = withService(query, service).getResultList();
        for (Object[] row : rows) {
            counts.put((Severity) row[0], (Long) row[1]);
        }
        return counts;
    }

    /**
     * GET /api/alerts/counts: number of alerts per status, plus "ALL", for one service (null = all services).
     * The UI shows them in the status tabs (Open 4, Acknowledged 1, ...) and in the nav badge.
     */
    public Map<String, Long> countByStatus(String service) {
        Map<String, Long> counts = new LinkedHashMap<>();
        long all = 0;
        for (AlertStatus s : AlertStatus.values()) {
            counts.put(s.name(), 0L);
        }
        TypedQuery<Object[]> query = em.createQuery(
                "select a.status, count(a) from Alert a where 1 = 1" + serviceClause(service) + " group by a.status",
                Object[].class);
        List<Object[]> rows = withService(query, service).getResultList();
        for (Object[] row : rows) {
            counts.put(((AlertStatus) row[0]).name(), (Long) row[1]);
            all += (Long) row[1];
        }
        counts.put("ALL", all);
        return counts;
    }

    /** For /api/stats/summary: alerts created since the given time. */
    public long countCreatedSince(Instant since) {
        return countCreatedSince(since, null);
    }

    /** Same, for one service only (null = all services). */
    public long countCreatedSince(Instant since, String service) {
        TypedQuery<Long> query = em.createQuery(
                "select count(a) from Alert a where a.createdAt >= :since" + serviceClause(service), Long.class)
                .setParameter("since", since);
        return withService(query, service).getSingleResult();
    }

    /** The service condition is only added when a service is given (no "is null" trick: PostgreSQL dislikes it). */
    private static String serviceClause(String service) {
        return service == null ? "" : " and a.service = :service";
    }

    private static <T> TypedQuery<T> withService(TypedQuery<T> query, String service) {
        return service == null ? query : query.setParameter("service", service);
    }

    private Alert load(long id) {
        Alert alert = em.find(Alert.class, id);
        if (alert == null) {
            throw ApiException.notFound("No alert with id " + id);
        }
        return alert;
    }

    /**
     * Why the next firing of a rule for this key would NOT create a new alert, or empty if it would.
     * Used by the "Simulate attack" menu, whose ERROR_BURST and LATENCY_SPIKE attacks always use the same key
     * (the service name): without this the user sees no new alert and does not know why.
     * <ul>
     *   <li>an OPEN alert exists for the rule and key: the firing is added to it (de-duplication);</li>
     *   <li>otherwise, the newest alert for the key was created less than the rule's cooldown ago.</li>
     * </ul>
     * The cooldown is computed from createdAt, like RuleEngine does (it remembers the time of the last creation).
     */
    @RolesAllowed("ADMIN")
    public Optional<AlertBlock> blockingAlert(RuleType type, String key, Instant now) {
        String query = "select a from Alert a join fetch a.rule where a.rule.type = :type and a.alertKey = :key";
        List<Alert> open = em.createQuery(query + " and a.status = :open order by a.createdAt desc", Alert.class)
                .setParameter("type", type)
                .setParameter("key", key)
                .setParameter("open", AlertStatus.OPEN)
                .setMaxResults(1)
                .getResultList();
        List<Alert> newest = open.isEmpty()
                ? em.createQuery(query + " order by a.createdAt desc", Alert.class)
                        .setParameter("type", type)
                        .setParameter("key", key)
                        .setMaxResults(1)
                        .getResultList()
                : open;
        if (newest.isEmpty()) {
            return Optional.empty();
        }
        Alert a = newest.get(0);
        return AlertBlock.of(a.getId(), a.getStatus(), a.getCreatedAt(), a.getRule().getCooldownSeconds(), now);
    }

    private Alert findOpen(Rule rule, String key) {
        List<Alert> found = em.createQuery(
                        "select a from Alert a where a.rule.id = :ruleId and a.alertKey = :key and a.status = :open"
                                + " order by a.createdAt desc", Alert.class)
                .setParameter("ruleId", rule.getId())
                .setParameter("key", key)
                .setParameter("open", AlertStatus.OPEN)
                .setMaxResults(1)
                .getResultList();
        return found.isEmpty() ? null : found.get(0);
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        return b == null || a.isAfter(b) ? a : b;
    }
}
