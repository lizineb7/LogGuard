package com.loguard.processing.alert;

import com.loguard.processing.entity.Alert;
import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;

import java.time.Instant;

/** An alert as the REST API returns it (JSON). A copy of the entity, so no JPA object leaves the service. */
public record AlertView(long id, RuleType rule, String ruleName, Severity severity, AlertStatus status,
                        String title, String details, String sourceIp, String username, String service,
                        int eventCount, Instant windowStart, Instant windowEnd, Instant createdAt, Instant lastSeen,
                        String acknowledgedBy, Instant acknowledgedAt, Instant resolvedAt) {

    public static AlertView of(Alert a) {
        return new AlertView(a.getId(), a.getRule().getType(), a.getRule().getName(), a.getSeverity(), a.getStatus(),
                a.getTitle(), a.getDetails(), a.getSourceIp(), a.getUsername(), a.getService(),
                a.getEventCount(), a.getWindowStart(), a.getWindowEnd(), a.getCreatedAt(), a.getLastSeen(),
                a.getAcknowledgedBy(), a.getAcknowledgedAt(), a.getResolvedAt());
    }
}
