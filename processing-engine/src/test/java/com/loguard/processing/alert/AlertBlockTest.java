package com.loguard.processing.alert;

import com.loguard.processing.entity.AlertStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When does an existing alert stop a new one (the "Simulate attack" warning)? */
class AlertBlockTest {

    private static final Instant NOW = Instant.parse("2026-12-13T02:00:00Z");

    @Test
    void anOpenAlertAbsorbsTheNextFiringWhateverItsAge() {
        Optional<AlertBlock> block = AlertBlock.of(9, AlertStatus.OPEN, NOW.minusSeconds(3 * 3600), 120, NOW);
        assertEquals(new AlertBlock(9, AlertBlock.Reason.OPEN, null), block.orElseThrow());
    }

    @Test
    void aResolvedAlertBlocksOnlyDuringTheCooldown() {
        Optional<AlertBlock> block = AlertBlock.of(9, AlertStatus.RESOLVED, NOW.minusSeconds(60), 120, NOW);
        assertEquals(AlertBlock.Reason.COOLDOWN, block.orElseThrow().reason());
        assertEquals(NOW.plusSeconds(60), block.orElseThrow().cooldownEnd());

        assertTrue(AlertBlock.of(9, AlertStatus.RESOLVED, NOW.minusSeconds(120), 120, NOW).isEmpty());
    }

    @Test
    void anAcknowledgedAlertIsNotUpdatedSoOnlyTheCooldownCounts() {
        assertTrue(AlertBlock.of(6, AlertStatus.ACKNOWLEDGED, NOW.minusSeconds(3600), 180, NOW).isEmpty());
        assertEquals(AlertBlock.Reason.COOLDOWN,
                AlertBlock.of(6, AlertStatus.ACKNOWLEDGED, NOW.minusSeconds(10), 180, NOW).orElseThrow().reason());
    }
}
