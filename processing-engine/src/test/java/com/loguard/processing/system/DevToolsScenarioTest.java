package com.loguard.processing.system;

import com.loguard.processing.alert.AlertBlock;
import com.loguard.processing.api.ApiException;
import com.loguard.processing.system.DevTools.Scenario;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DevToolsScenarioTest {

    @Test
    void namesFromTheUiAndFromCurlAreAccepted() {
        assertEquals(Scenario.ERROR_BURST, Scenario.parse("ERROR_BURST"));
        assertEquals(Scenario.ERROR_BURST, Scenario.parse("error-burst"));
        assertEquals(Scenario.ACCOUNT_COMPROMISE, Scenario.parse(" account_compromise "));
    }

    @Test
    void noScenarioMeansBruteForceAsBefore() {
        assertEquals(Scenario.BRUTE_FORCE, Scenario.parse(null));
        assertEquals(Scenario.BRUTE_FORCE, Scenario.parse(""));
    }

    @Test
    void unknownScenarioIsA400ListingTheChoices() {
        ApiException e = assertThrows(ApiException.class, () -> Scenario.parse("ddos"));
        assertTrue(e.getMessage().contains("LATENCY_SPIKE"), e.getMessage());
    }

    @Test
    void eachScenarioRaisesTheExpectedRule() {
        assertEquals("BRUTE_FORCE", Scenario.CREDENTIAL_STUFFING.rule());
        assertEquals("SUSPICIOUS_LOGIN", Scenario.ACCOUNT_COMPROMISE.rule());
        assertEquals("ERROR_BURST", Scenario.ERROR_BURST.rule());
        assertEquals("LATENCY_SPIKE", Scenario.LATENCY_SPIKE.rule());
    }

    @Test
    void credentialStuffingUsesDifferentNamesAndStaysOverTheBruteForceThreshold() {
        assertEquals(DevTools.STUFFING_USERS.size(), DevTools.STUFFING_USERS.stream().distinct().count());
        assertTrue(DevTools.STUFFING_USERS.size() >= 5);
        assertTrue(DevTools.COMPROMISE_FAILURES < 5, "must stay under BRUTE_FORCE so only SUSPICIOUS_LOGIN fires");
    }

    @Test
    void anOpenAlertIsExplainedWithItsId() {
        DevTools.Simulation base = new DevTools.Simulation("ERROR_BURST", "ERROR_BURST", null, 30, "30 orders sent");
        DevTools.Simulation r = base.with(new AlertBlock(9, AlertBlock.Reason.OPEN, null), "Error burst", "api-service");
        assertEquals(9L, r.existingAlertId());
        assertTrue(r.alertNote().contains("#9") && r.alertNote().contains("OPEN"), r.alertNote());
        assertEquals("30 orders sent", r.summary());
    }

    @Test
    void aCooldownGivesTheTimeANewAlertIsPossible() {
        AlertBlock block = new AlertBlock(12, AlertBlock.Reason.COOLDOWN, Instant.parse("2026-12-13T02:03:00Z"));
        String note = DevTools.note(block, "Latency spike", "api-service");
        assertTrue(note.contains("02:03:00 UTC"), note);
    }

    @Test
    void noBlockingAlertMeansNoNote() {
        DevTools.Simulation r = new DevTools.Simulation("LATENCY_SPIKE", "LATENCY_SPIKE", null, 20, "x")
                .with(null, "Latency spike", "api-service");
        assertNull(r.alertNote());
        assertNull(r.existingAlertId());
    }
}
