package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import com.loguard.processing.entity.RuleType;

import java.util.Optional;

/** One detection rule: look at one event, update the windows, say whether the rule fires. */
public interface Detector {

    RuleType type();

    Optional<AlertCandidate> evaluate(LogEvent e, RuleConfig cfg, WindowStore windows);
}