package com.loguard.processing.alert;

import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;

import java.time.Instant;

/**
 * Filters of GET /api/alerts. Any field may be null (= no filter). from/to apply to createdAt.
 * service: the alert's service (auth-service, web-service, api-service), the UI's global service filter.
 */
public record AlertFilter(AlertStatus status, Severity severity, RuleType rule, Instant from, Instant to,
                          String service) {
}
