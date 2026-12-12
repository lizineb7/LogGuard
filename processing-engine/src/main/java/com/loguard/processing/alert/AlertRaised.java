package com.loguard.processing.alert;

import com.loguard.processing.entity.Alert;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;

import java.time.Instant;

/**
 * CDI event fired (asynchronously) when a NEW alert has been saved.
 * Observers: EmailNotifier (email to MailHog) and, on Day 5, AlertWebSocket (live toast in the UI).
 *
 * It carries a copy of the alert's data, so observers never touch the database or a JPA entity
 * from another thread.
 */
public record AlertRaised(long alertId, RuleType ruleType, Severity severity, String title, String details,
                          String sourceIp, String username, String service, int eventCount,
                          Instant windowStart, Instant windowEnd, Instant createdAt) {

    static AlertRaised of(Alert alert, RuleType ruleType) {
        return new AlertRaised(alert.getId(), ruleType, alert.getSeverity(), alert.getTitle(), alert.getDetails(),
                alert.getSourceIp(), alert.getUsername(), alert.getService(), alert.getEventCount(),
                alert.getWindowStart(), alert.getWindowEnd(), alert.getCreatedAt());
    }
}
