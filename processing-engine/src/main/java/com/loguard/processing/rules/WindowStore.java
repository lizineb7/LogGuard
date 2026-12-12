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
 *
 * Two kinds of windows:
 *   - add(...)       counts events (BRUTE_FORCE, ERROR_BURST)
 *   - addSample(...) keeps a value per event and gives the average (LATENCY_SPIKE)
 */
public class WindowStore {

    /** One measured value at one time (e.g. a request's latencyMs). */
    public record Sample(Instant ts, long value) {
    }

    /** Content of a sample window after adding a value. */
    public record SampleStats(int count, double average, Instant oldest) {
    }

    private final Map<String, ArrayDeque<Instant>> windows = new HashMap<>();
    private final Map<String, ArrayDeque<Sample>> samples = new HashMap<>();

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

    /** Records a value at time ts and returns count, average and oldest time of the key's samples in [ts - window, ts]. */
    public synchronized SampleStats addSample(String key, Instant ts, long value, Duration window) {
        ArrayDeque<Sample> values = samples.computeIfAbsent(key, k -> new ArrayDeque<>());
        values.addLast(new Sample(ts, value));
        Instant cutoff = ts.minus(window);
        while (!values.isEmpty() && values.peekFirst().ts().isBefore(cutoff)) {
            values.pollFirst();
        }
        long sum = 0;
        for (Sample sample : values) {
            sum += sample.value();
        }
        return new SampleStats(values.size(), (double) sum / values.size(), values.peekFirst().ts());
    }

    /**
     * How many events the key has in [ts - window, ts], WITHOUT adding one (older entries are dropped).
     * Used by SUSPICIOUS_LOGIN: on a LOGIN_SUCCESS, how many LOGIN_FAILED came just before from that IP.
     */
    public synchronized int countInWindow(String key, Instant ts, Duration window) {
        ArrayDeque<Instant> times = windows.get(key);
        if (times == null) {
            return 0;
        }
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
        samples.values().removeIf(values -> values.isEmpty() || values.peekLast().ts().isBefore(cutoff));
    }

    public synchronized int size() {
        return windows.size() + samples.size();
    }

    public synchronized void clear() {
        windows.clear();
        samples.clear();
    }
}