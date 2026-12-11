package com.loguard.processing.rules;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cooldown decision of RuleEngine (the de-duplication itself needs the database: tested in Docker / e2e). */
class RuleEngineCooldownTest {

    private static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    @Test
    void noPreviousAlertMeansCooldownIsOver() {
        assertTrue(RuleEngine.isCooldownOver(null, T0, 120));
    }

    @Test
    void insideTheCooldownNoNewAlert() {
        assertFalse(RuleEngine.isCooldownOver(T0, T0.plusSeconds(119), 120));
    }

    @Test
    void cooldownEndsAfterItsDuration() {
        assertTrue(RuleEngine.isCooldownOver(T0, T0.plusSeconds(120), 120));
    }

    @Test
    void zeroCooldownNeverBlocks() {
        assertTrue(RuleEngine.isCooldownOver(T0, T0, 0));
    }

    @Test
    void eventOlderThanThePreviousAlertIsNotBlocked() {
        // out-of-order event: the guide's rule is based on event time, so it does not count as "inside"
        assertTrue(RuleEngine.isCooldownOver(T0, T0.minusSeconds(5), 120));
    }
}
