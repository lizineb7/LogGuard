package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * ERROR_BURST: counts error events per service.
 * An error is an event with level=ERROR or an HTTP status >= 500.
 * Fires when the count in the window reaches the threshold (default: 10 in 30 s).
 * It fires again for every further error; the RuleEngine applies cooldown and de-duplication.
 *
 * Calibration (guide 11.3): with the baseline ~3% errors, normal traffic stays far below 10 in 30 s;
 * /sim/incident?errorRate=0.6 reaches it within seconds. One failed request gives two error events
 * (INTERNAL_ERROR + HTTP_REQUEST 500), which the threshold takes into account.
 */
public class ErrorBurstDetector implements Detector {

    @Override
    public RuleType type() {
        return RuleType.ERROR_BURST;
    }

    @Override
    public Optional<AlertCandidate> evaluate(LogEvent e, RuleConfig cfg, WindowStore windows) {
        if (!isError(e) || e.getService() == null || e.getService().isBlank()) {
            return Optional.empty();
        }
        Instant ts = e.getTimestamp() != null ? e.getTimestamp() : Instant.now();
        String key = "ERROR_BURST:" + e.getService();
        int count = windows.add(key, ts, Duration.ofSeconds(cfg.windowSeconds()));
        if (count < cfg.threshold()) {
            return Optional.empty();
        }
        String details = count + " errors on " + e.getService() + " within " + cfg.windowSeconds()
                + " s (last: " + e.getEvent() + (e.getPath() != null ? " " + e.getPath() : "") + ")";
        return Optional.of(new AlertCandidate(
                RuleType.ERROR_BURST, cfg.severity(), e.getService(),
                "Error burst on " + e.getService(), details,
                null, null, e.getService(), count, windows.oldest(key), ts));
    }

    static boolean isError(LogEvent e) {
        return "ERROR".equals(e.getLevel()) || (e.getStatus() != null && e.getStatus() >= 500);
    }
}
