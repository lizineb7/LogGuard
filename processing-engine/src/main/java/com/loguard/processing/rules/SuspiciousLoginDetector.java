package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * SUSPICIOUS_LOGIN: a LOGIN_SUCCESS from an IP that had at least `threshold` LOGIN_FAILED within the
 * window (default: 3 failures in the last 300 s). Typical case: the attacker guessed the password.
 *
 * LOGIN_FAILED events are only remembered (own window, separate from BRUTE_FORCE because the window is
 * different); the alert is decided when the LOGIN_SUCCESS arrives. Key = source IP.
 * Normal traffic only logs in with correct passwords, so it never fires.
 */
public class SuspiciousLoginDetector implements Detector {

    static final String FAILED = "LOGIN_FAILED";
    static final String SUCCESS = "LOGIN_SUCCESS";

    @Override
    public RuleType type() {
        return RuleType.SUSPICIOUS_LOGIN;
    }

    @Override
    public Optional<AlertCandidate> evaluate(LogEvent e, RuleConfig cfg, WindowStore windows) {
        String ip = e.getIp();
        if (ip == null || ip.isBlank()) {
            return Optional.empty();
        }
        Instant ts = e.getTimestamp() != null ? e.getTimestamp() : Instant.now();
        String key = "SUSPICIOUS_LOGIN:" + ip;
        Duration window = Duration.ofSeconds(cfg.windowSeconds());

        if (FAILED.equals(e.getEvent())) {
            windows.add(key, ts, window);
            return Optional.empty();
        }
        if (!SUCCESS.equals(e.getEvent())) {
            return Optional.empty();
        }

        int failures = windows.countInWindow(key, ts, window);
        if (failures < cfg.threshold()) {
            return Optional.empty();
        }
        String user = e.getUser() != null ? e.getUser() : "?";
        String details = "Successful login of '" + user + "' from " + ip + " after " + failures
                + " failed logins within " + cfg.windowSeconds() + " s";
        return Optional.of(new AlertCandidate(
                RuleType.SUSPICIOUS_LOGIN, cfg.severity(), ip,
                "Suspicious login of " + user + " from " + ip, details,
                ip, e.getUser(), e.getService(), failures + 1, windows.oldest(key), ts));
    }
}
