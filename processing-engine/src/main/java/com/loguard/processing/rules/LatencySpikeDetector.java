package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * LATENCY_SPIKE: average response time per service over the window.
 * Fires when the average latencyMs reaches the threshold (default: 1000 ms over 60 s),
 * with at least MIN_SAMPLES requests in the window (so one slow request alone never fires).
 *
 * Only HTTP_REQUEST events are measured: every request produces exactly one, so the average is
 * "per request". (LOGIN_SUCCESS / ORDER_CREATED also carry latencyMs for the same request and
 * would count it twice.)
 *
 * Calibration (guide 11.3): baseline = 0-100 ms plus 1500 ms for ~10% of requests, about 200 ms
 * on average; /sim/incident?slowRate=0.8 gives about 1250 ms and fires.
 */
public class LatencySpikeDetector implements Detector {

    static final int MIN_SAMPLES = 10;
    static final String EVENT = "HTTP_REQUEST";

    @Override
    public RuleType type() {
        return RuleType.LATENCY_SPIKE;
    }

    @Override
    public Optional<AlertCandidate> evaluate(LogEvent e, RuleConfig cfg, WindowStore windows) {
        if (!EVENT.equals(e.getEvent()) || e.getLatencyMs() == null
                || e.getService() == null || e.getService().isBlank()) {
            return Optional.empty();
        }
        Instant ts = e.getTimestamp() != null ? e.getTimestamp() : Instant.now();
        String key = "LATENCY_SPIKE:" + e.getService();
        WindowStore.SampleStats stats = windows.addSample(key, ts, e.getLatencyMs(),
                Duration.ofSeconds(cfg.windowSeconds()));
        if (stats.count() < MIN_SAMPLES || stats.average() < cfg.threshold()) {
            return Optional.empty();
        }
        long average = Math.round(stats.average());
        String details = "Average latency " + average + " ms over " + stats.count() + " requests on "
                + e.getService() + " within " + cfg.windowSeconds() + " s (threshold " + cfg.threshold() + " ms)";
        return Optional.of(new AlertCandidate(
                RuleType.LATENCY_SPIKE, cfg.severity(), e.getService(),
                "Latency spike on " + e.getService() + " (avg " + average + " ms)", details,
                null, null, e.getService(), stats.count(), stats.oldest(), ts));
    }
}
