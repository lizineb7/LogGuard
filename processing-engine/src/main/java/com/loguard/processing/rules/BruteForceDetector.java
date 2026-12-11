package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * BRUTE_FORCE: counts LOGIN_FAILED events per source IP.
 * Fires when the count in the window reaches the threshold (default: 5 in 60 s).
 * It fires again for every further failure; the RuleEngine applies the cooldown.
 */
@ApplicationScoped
public class BruteForceDetector implements Detector {

    static final String EVENT = "LOGIN_FAILED";

    @Override
    public RuleType type() {
        return RuleType.BRUTE_FORCE;
    }

    @Override
    public Optional<AlertCandidate> evaluate(LogEvent e, RuleConfig cfg, WindowStore windows) {
        if (!EVENT.equals(e.getEvent()) || e.getIp() == null || e.getIp().isBlank()) {
            return Optional.empty();
        }
        Instant ts = e.getTimestamp() != null ? e.getTimestamp() : Instant.now();
        String key = "BRUTE_FORCE:" + e.getIp();
        int count = windows.add(key, ts, Duration.ofSeconds(cfg.windowSeconds()));
        if (count < cfg.threshold()) {
            return Optional.empty();
        }
        Instant start = windows.oldest(key);
        String details = count + " failed logins from " + e.getIp() + " within "
                + cfg.windowSeconds() + " s (last user tried: " + e.getUser() + ")";
        return Optional.of(new AlertCandidate(
                RuleType.BRUTE_FORCE, cfg.severity(), e.getIp(),
                "Brute force from " + e.getIp(), details,
                e.getIp(), e.getUser(), e.getService(), count, start, ts));
    }
}