package com.loguard.processing.rules;

import com.loguard.processing.entity.Rule;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;

public record RuleConfig(RuleType type, int threshold, int windowSeconds,
                         int cooldownSeconds, Severity severity) {

    public static RuleConfig from(Rule rule) {
        return new RuleConfig(rule.getType(), rule.getThreshold(), rule.getWindowSeconds(),
                rule.getCooldownSeconds(), rule.getSeverity());
    }
}