package com.loguard.processing.rules;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WindowStoreSamplesTest {

    private static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");
    private static final Duration WINDOW = Duration.ofSeconds(60);

    @Test
    void averageOfTheSamplesInTheWindow() {
        WindowStore store = new WindowStore();
        store.addSample("k", T0, 100, WINDOW);
        WindowStore.SampleStats stats = store.addSample("k", T0.plusSeconds(1), 300, WINDOW);
        assertEquals(2, stats.count());
        assertEquals(200.0, stats.average());
        assertEquals(T0, stats.oldest());
    }

    @Test
    void oldSamplesAreEvicted() {
        WindowStore store = new WindowStore();
        store.addSample("k", T0, 5000, WINDOW);
        WindowStore.SampleStats stats = store.addSample("k", T0.plusSeconds(61), 100, WINDOW);
        assertEquals(1, stats.count());
        assertEquals(100.0, stats.average());
    }

    @Test
    void cleanupRemovesStaleSampleWindows() {
        WindowStore store = new WindowStore();
        store.addSample("k", T0, 100, WINDOW);
        store.cleanup(T0.plusSeconds(3600), Duration.ofSeconds(600));
        assertEquals(0, store.size());
    }
}
