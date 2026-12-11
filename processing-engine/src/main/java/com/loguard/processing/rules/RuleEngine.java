package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.Alert;
import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.Rule;
import com.loguard.processing.entity.RuleType;
import jakarta.annotation.PostConstruct;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/* Receives every event from the queue consumer (MDB). */
@Singleton
public class RuleEngine {

    private static final Logger LOG = Logger.getLogger(RuleEngine.class.getName());
    private static final long RULE_REFRESH_MILLIS = 5_000L;

    @PersistenceContext(unitName = "loguardPU")
    EntityManager em;

    private final WindowStore windows = new WindowStore();
    private final Map<RuleType, Detector> detectors = new EnumMap<>(RuleType.class);
    private final Map<String, Instant> lastAlertAt = new ConcurrentHashMap<>();

    private volatile long lastRuleLoadMs = 0L;
    private Map<RuleType, Rule> rulesByType = new EnumMap<>(RuleType.class);

    @PostConstruct
    void init() {
        registerDetector(new BruteForceDetector());
        refreshRulesIfNeeded(true);
    }

    private void registerDetector(Detector detector) {
        detectors.put(detector.type(), detector);
    }

    @Lock(LockType.WRITE)
    public void process(LogEvent event) {
        if (event == null) {
            return;
        }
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
            Instant previousAlert = lastAlertAt.get(cooldownKey);

            if (previousAlert != null && cfg.cooldownSeconds() > 0) {
                Duration elapsed = Duration.between(previousAlert, eventTime);
                if (!elapsed.isNegative() && elapsed.getSeconds() < cfg.cooldownSeconds()) {
                    continue;
                }
            }

            persistAlert(rule, candidate, eventTime);
            lastAlertAt.put(cooldownKey, eventTime);
        }
    }

    private void persistAlert(Rule rule, AlertCandidate candidate, Instant eventTime) {
        Alert alert = new Alert();
        alert.setRule(rule);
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
        windows.cleanup(Instant.now(), Duration.ofSeconds(Math.max(maxWindowSeconds * 2L, 600L)));
    }
}