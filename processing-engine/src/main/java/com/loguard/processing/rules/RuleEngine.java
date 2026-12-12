package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.alert.AlertRaised;
import com.loguard.processing.alert.AlertService;
import com.loguard.processing.entity.Rule;
import com.loguard.processing.entity.RuleType;
import jakarta.annotation.PostConstruct;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/*
 * Receives every event from the queue consumer (MDB).
 *
 * NOT_SUPPORTED: the engine does not run inside the MDB's transaction (it is suspended while process()
 * runs). Reading the rules works without a transaction, and a database error here can no longer mark the
 * MDB's transaction for rollback. Alerts are saved by AlertService in their own transaction.
 * process() never throws: a failure is logged and the log message is still acknowledged
 * (otherwise JMS would redeliver it and it would be indexed again in Elasticsearch).
 *
 * For each event: every enabled rule's detector evaluates it; when one fires, AlertService either updates
 * the OPEN alert of that rule and key (de-duplication), or creates a new one if the cooldown is over.
 * A new alert fires the async CDI event AlertRaised (email now, WebSocket on Day 5).
 */
@Singleton
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class RuleEngine {

    private static final Logger LOG = Logger.getLogger(RuleEngine.class.getName());
    private static final long RULE_REFRESH_MILLIS = 5_000L;

    @PersistenceContext(unitName = "loguardPU")
    EntityManager em;

    @Inject
    AlertService alerts;

    @Inject
    Event<AlertRaised> alertRaised;

    private final WindowStore windows = new WindowStore();
    private final Map<RuleType, Detector> detectors = new EnumMap<>(RuleType.class);
    private final Map<String, Instant> lastAlertAt = new ConcurrentHashMap<>();

    private volatile long lastRuleLoadMs = 0L;
    private Map<RuleType, Rule> rulesByType = new EnumMap<>(RuleType.class);

    @PostConstruct
    void init() {
        registerDetector(new BruteForceDetector());
        registerDetector(new ErrorBurstDetector());
        registerDetector(new LatencySpikeDetector());
        registerDetector(new SuspiciousLoginDetector());
        refreshRulesIfNeeded(true);
    }

    /**
     * A rule was edited in the UI (RuleService fires RuleChanged). AFTER_SUCCESS: runs only once the edit is
     * committed, so the next event reloads the new values from the database instead of waiting up to 5 s.
     */
    @Lock(LockType.READ)
    public void onRuleChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) RuleChanged change) {
        lastRuleLoadMs = 0L;
        LOG.info(() -> "Rule " + change.type() + " changed: reloading the rules on the next event");
    }

    private void registerDetector(Detector detector) {
        detectors.put(detector.type(), detector);
    }

    @Lock(LockType.WRITE)
    public void process(LogEvent event) {
        if (event == null) {
            return;
        }
        try {
            evaluate(event);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Rule evaluation failed for " + event, e);
        }
    }

    private void evaluate(LogEvent event) {
        refreshRulesIfNeeded(false);

        Instant eventTime = event.getTimestamp() != null ? event.getTimestamp() : Instant.now();

        for (Map.Entry<RuleType, Detector> entry : detectors.entrySet()) {
            RuleType type = entry.getKey();
            Detector detector = entry.getValue();
            Rule rule = rulesByType.get(type);

            if (rule == null || !rule.isEnabled()) {
                continue;
            }

            RuleConfig cfg = RuleConfig.from(rule);
            Optional<AlertCandidate> candidateOpt = detector.evaluate(event, cfg, windows);
            if (candidateOpt.isEmpty()) {
                continue;
            }

            AlertCandidate candidate = candidateOpt.get();
            String cooldownKey = type.name() + ":" + candidate.key();
            boolean cooldownOver = isCooldownOver(lastAlertAt.get(cooldownKey), eventTime, cfg.cooldownSeconds());

            try {
                // own transaction (REQUIRES_NEW): updates the OPEN alert, or creates one if the cooldown is over
                Optional<AlertRaised> created = alerts.record(rule, candidate, eventTime, cooldownOver);
                if (created.isPresent()) {
                    lastAlertAt.put(cooldownKey, eventTime);   // cooldown starts only once really saved
                    alertRaised.fireAsync(created.get());      // after the commit: email, later WebSocket
                }
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Could not save alert '" + candidate.title() + "', will retry on the next event", e);
            }
        }
    }

    static boolean isCooldownOver(Instant previousAlert, Instant eventTime, int cooldownSeconds) {
        if (previousAlert == null || cooldownSeconds <= 0) {
            return true;
        }
        Duration elapsed = Duration.between(previousAlert, eventTime);
        return elapsed.isNegative() || elapsed.getSeconds() >= cooldownSeconds;
    }

    private void refreshRulesIfNeeded(boolean force) {
        if (em == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && (now - lastRuleLoadMs) < RULE_REFRESH_MILLIS) {
            return;
        }
        try {
            List<Rule> loaded = em.createQuery("SELECT r FROM Rule r", Rule.class).getResultList();
            Map<RuleType, Rule> next = new EnumMap<>(RuleType.class);
            for (Rule r : loaded) {
                if (r.getType() != null) {
                    next.put(r.getType(), r);
                }
            }
            rulesByType = next;
            lastRuleLoadMs = now;
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Failed to refresh rules from database", e);
        }
    }

    @Schedule(second = "0", minute = "*/1", hour = "*", persistent = false)
    @Lock(LockType.WRITE)
    void cleanupWindows() {
        int maxWindowSeconds = rulesByType.values().stream()
                .mapToInt(r -> Math.max(r.getWindowSeconds(), r.getCooldownSeconds()))
                .max()
                .orElse(300);
        Instant now = Instant.now();
        Duration maxAge = Duration.ofSeconds(Math.max(maxWindowSeconds * 2L, 600L));
        windows.cleanup(now, maxAge);
        Instant cutoff = now.minus(maxAge);
        lastAlertAt.values().removeIf(t -> t.isBefore(cutoff));   // cooldowns long over: forget them
    }
}