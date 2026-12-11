package com.loguard.processing.rules;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class WindowStoreTest {

    private static final Instant T0 = Instant.parse("2026-12-10T10:00:00Z");
    private static final Duration WINDOW = Duration.ofSeconds(60);

    private final WindowStore store = new WindowStore();

    @Test
    void addReturnsTheCountInsideTheWindow() {
        assertEquals(1, store.add("k", T0, WINDOW));
        assertEquals(2, store.add("k", T0.plusSeconds(10), WINDOW));
        assertEquals(3, store.add("k", T0.plusSeconds(20), WINDOW));
    }

    @Test
    void oldEntriesAreEvicted() {
        store.add("k", T0, WINDOW);
        store.add("k", T0.plusSeconds(30), WINDOW);
        assertEquals(1, store.add("k", T0.plusSeconds(100), WINDOW));
    }

    @Test
    void windowIncludesItsBoundary() {
        store.add("k", T0, WINDOW);
        assertEquals(2, store.add("k", T0.plusSeconds(60), WINDOW));
    }

    @Test
    void keysAreIndependent() {
        store.add("a", T0, WINDOW);
        store.add("b", T0, WINDOW);
        store.add("a", T0.plusSeconds(1), WINDOW);
        assertEquals(2, store.count("a"));
        assertEquals(1, store.count("b"));
        assertEquals(0, store.count("unknown"));
    }

    @Test
    void cleanupRemovesExpiredWindows() {
        store.add("a", T0, WINDOW);
        store.add("b", T0, WINDOW);
        store.cleanup(T0.plusSeconds(1000), WINDOW);
        assertEquals(0, store.size());
    }
}