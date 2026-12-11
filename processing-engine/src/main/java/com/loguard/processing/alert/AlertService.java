package com.loguard.processing.alert;

import com.loguard.processing.entity.Alert;
import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.Rule;
import com.loguard.processing.rules.AlertCandidate;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.Instant;
import java.util.List;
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
 */
@Stateless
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
