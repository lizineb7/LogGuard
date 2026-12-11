package com.loguard.processing.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Sliding time windows, one per key (e.g. "BRUTE_FORCE:203.0.113.66").
 * Time always comes from the EVENT's timestamp, never from the wall clock.
 */
public class WindowStore {

    private final Map<String, ArrayDeque<Instant>> windows = new HashMap<>();

    /** Records an event at time ts and returns how many events the key has in [ts - window, ts]. */
    public synchronized int add(String key, Instant ts, Duration window) {
        ArrayDeque<Instant> times = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        times.addLast(ts);
        Instant cutoff = ts.minus(window);
        while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
            times.pollFirst();
        }
        return times.size();
    }

    public synchronized int count(String key) {
        ArrayDeque<Instant> times = windows.get(key);
        return times == null ? 0 : times.size();
    }

    /** Oldest event time still in the window of this key, or null. */
    public synchronized Instant oldest(String key) {
        ArrayDeque<Instant> times = windows.get(key);
        return times == null ? null : times.peekFirst();
    }

    /** Removes windows whose newest event is older than now - maxAge (called once a minute on Day 3). */
    public synchronized void cleanup(Instant now, Duration maxAge) {
        Instant cutoff = now.minus(maxAge);
        Iterator<Map.Entry<String, ArrayDeque<Instant>>> it = windows.entrySet().iterator();
        while (it.hasNext()) {
            ArrayDeque<Instant> times = it.next().getValue();
            if (times.isEmpty() || times.peekLast().isBefore(cutoff)) {
                it.remove();
            }
        }
    }

    public synchronized int size() {
        return windows.size();
    }

    public synchronized void clear() {
        windows.clear();
    }
}