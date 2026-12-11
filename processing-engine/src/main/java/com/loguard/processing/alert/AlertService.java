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
import java.util.logging.Logger;

/**
 * Saves alerts in PostgreSQL (guide 11.4).
 *
 * REQUIRES_NEW: every alert is saved in its OWN transaction, separate from the MDB's transaction that
 * delivered the log message. If the database fails, only this small transaction rolls back and the caller
 * gets an exception it can catch; the log message is NOT redelivered (which would index it again in
 * Elasticsearch and run the rules again).
 *
 * Student B: de-duplication of OPEN alerts and Event.fireAsync(AlertRaised) for email/WebSocket go here.
 */
@Stateless
public class AlertService {

    private static final Logger LOG = Logger.getLogger(AlertService.class.getName());

    @PersistenceContext(unitName = "loguardPU")
    EntityManager em;

    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public Alert create(Rule rule, AlertCandidate candidate, Instant eventTime) {
        Alert alert = new Alert();
        // the Rule given by RuleEngine was loaded earlier (detached): link it by id only
        alert.setRule(em.getReference(Rule.class, rule.getId()));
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
        LOG.info(() -> "Alert persisted [" + candidate.ruleType() + "]: " + candidate.title()
                + " (count=" + candidate.eventCount() + ")");
        return alert;
    }
}
