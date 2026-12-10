package com.loguard.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChaosConfigTest {

    @Test
    void probabilityZeroNeverFailsAndOneAlwaysFails() {
        ChaosConfig never = new ChaosConfig(0.0, 0, 0.0);
        ChaosConfig always = new ChaosConfig(0.0, 0, 1.0);
        for (int i = 0; i < 1000; i++) {
            assertFalse(never.shouldFail());
            assertTrue(always.shouldFail());
        }
    }

    @Test
    void incidentThenResetRestoresBaseline() {
        ChaosConfig chaos = new ChaosConfig(0.10, 1500, 0.03);
        chaos.incident(0.6, 0.3);
        assertEquals(0.6, chaos.getErrorProb());
        assertEquals(0.3, chaos.getSlowProb());
        chaos.reset();
        assertEquals(0.03, chaos.getErrorProb());
        assertEquals(0.10, chaos.getSlowProb());
    }

    @Test
    void probabilitiesAreClamped() {
        ChaosConfig chaos = new ChaosConfig(0.10, 1500, 0.03);
        chaos.incident(5.0, -1.0);
        assertEquals(1.0, chaos.getErrorProb());
        assertEquals(0.0, chaos.getSlowProb());
    }
}
