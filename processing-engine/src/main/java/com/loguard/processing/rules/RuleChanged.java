package com.loguard.processing.rules;

import com.loguard.processing.entity.RuleType;

/** CDI event: a rule was edited through the REST API. RuleEngine observes it and reloads its cached rules. */
public record RuleChanged(RuleType type) {
}
