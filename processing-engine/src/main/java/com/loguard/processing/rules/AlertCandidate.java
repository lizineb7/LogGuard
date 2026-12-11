package com.loguard.processing.rules;

import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;

import java.time.Instant;

public record AlertCandidate(RuleType ruleType, Severity severity, String key, String title,
                             String details, String sourceIp, String username, String service,
                             int eventCount, Instant windowStart, Instant windowEnd) {
}