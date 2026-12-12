package com.loguard.processing.alert;

import com.loguard.processing.api.ApiException;
import org.junit.jupiter.api.Test;

import static com.loguard.processing.entity.AlertStatus.ACKNOWLEDGED;
import static com.loguard.processing.entity.AlertStatus.OPEN;
import static com.loguard.processing.entity.AlertStatus.RESOLVED;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** PATCH /api/alerts/{id}: which status changes are allowed. */
class AlertTransitionTest {

    @Test
    void openCanBeAcknowledgedOrResolved() {
        assertDoesNotThrow(() -> AlertService.checkTransition(OPEN, ACKNOWLEDGED));
        assertDoesNotThrow(() -> AlertService.checkTransition(OPEN, RESOLVED));
    }

    @Test
    void acknowledgedCanBeResolved() {
        assertDoesNotThrow(() -> AlertService.checkTransition(ACKNOWLEDGED, RESOLVED));
    }

    @Test
    void sameStatusAgainIsAccepted() {
        assertDoesNotThrow(() -> AlertService.checkTransition(ACKNOWLEDGED, ACKNOWLEDGED));
        assertDoesNotThrow(() -> AlertService.checkTransition(RESOLVED, RESOLVED));
    }

    @Test
    void noWayBack() {
        assertThrows(ApiException.class, () -> AlertService.checkTransition(ACKNOWLEDGED, OPEN));
        assertThrows(ApiException.class, () -> AlertService.checkTransition(RESOLVED, OPEN));
        assertThrows(ApiException.class, () -> AlertService.checkTransition(RESOLVED, ACKNOWLEDGED));
    }

    @Test
    void missingStatusIsRefused() {
        assertThrows(ApiException.class, () -> AlertService.checkTransition(OPEN, null));
    }
}
