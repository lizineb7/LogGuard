package com.loguard.processing.rules;

import com.loguard.processing.api.ApiException;
import com.loguard.processing.rules.RuleService.RuleUpdate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RuleServiceValidationTest {

    @Test
    void validValuesAndMissingFieldsAreAccepted() {
        assertDoesNotThrow(() -> RuleService.validate(new RuleUpdate(5, 60, 120, true, null)));
        assertDoesNotThrow(() -> RuleService.validate(new RuleUpdate(null, null, 0, null, null)));
    }

    @Test
    void zeroThresholdIsRefused() {
        ApiException e = assertThrows(ApiException.class, () -> RuleService.validate(new RuleUpdate(0, null, null, null, null)));
        assertEquals(400, e.getStatus());
    }

    @Test
    void windowMustBePositiveAndAtMostOneDay() {
        assertThrows(ApiException.class, () -> RuleService.validate(new RuleUpdate(null, 0, null, null, null)));
        assertThrows(ApiException.class, () -> RuleService.validate(new RuleUpdate(null, 86_401, null, null, null)));
    }

    @Test
    void negativeCooldownIsRefused() {
        assertThrows(ApiException.class, () -> RuleService.validate(new RuleUpdate(null, null, -1, null, null)));
    }
}
