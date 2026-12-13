package com.loguard.processing.alert;

import com.loguard.processing.entity.AlertStatus;

import java.time.Instant;
import java.util.Optional;

/**
 * Why the next firing of a rule for one key will not create a NEW alert (see AlertService.blockingAlert).
 *
 * @param alertId     the alert that blocks it: the OPEN alert the firing is added to, or the last alert created
 * @param reason      OPEN (de-duplication) or COOLDOWN
 * @param cooldownEnd when a new alert can be created again (COOLDOWN only, else null)
 */
public record AlertBlock(long alertId, Reason reason, Instant cooldownEnd) {

    public enum Reason { OPEN, COOLDOWN }

    /**
     * The decision for the newest alert of a rule and key (an OPEN one first, if any).
     * OPEN or ACKNOWLEDGED? Only OPEN alerts are updated by de-duplication (AlertService.record).
     */
    static Optional<AlertBlock> of(long alertId, AlertStatus status, Instant createdAt, int cooldownSeconds, Instant now) {
        if (status == AlertStatus.OPEN) {
            return Optional.of(new AlertBlock(alertId, Reason.OPEN, null));
        }
        if (createdAt == null || cooldownSeconds <= 0) {
            return Optional.empty();
        }
        Instant end = createdAt.plusSeconds(cooldownSeconds);
        return end.isAfter(now) ? Optional.of(new AlertBlock(alertId, Reason.COOLDOWN, end)) : Optional.empty();
    }
}
