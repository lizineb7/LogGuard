package com.loguard.common;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Controls how often a simulated service is slow or fails, so the demo can create
 * latency spikes and error bursts on demand.
 *
 * Baseline from environment variables: SIM_SLOW_PROB (0.10), SIM_SLOW_MS (1500), SIM_ERROR_PROB (0.03).
 * An "incident" raises the probabilities until reset() restores the baseline.
 * (The /sim/incident servlet that calls incident() and schedules reset() comes on Day 3.)
 */
@ApplicationScoped
public class ChaosConfig {

    private final double baseSlowProb;
    private final double baseErrorProb;
    private final int slowMs;

    private volatile double slowProb;
    private volatile double errorProb;

    public ChaosConfig() {
        this(Env.getDouble("SIM_SLOW_PROB", 0.10),
             Env.getInt("SIM_SLOW_MS", 1500),
             Env.getDouble("SIM_ERROR_PROB", 0.03));
    }

    /** Used by unit tests to set the probabilities directly. */
    ChaosConfig(double slowProb, int slowMs, double errorProb) {
        this.baseSlowProb = clamp(slowProb);
        this.baseErrorProb = clamp(errorProb);
        this.slowMs = Math.max(0, slowMs);
        reset();
    }

    /** Sleeps 0 to 100 ms, plus slowMs with probability slowProb. */
    public void applyDelay() {
        long ms = ThreadLocalRandom.current().nextInt(100) + (roll(slowProb) ? slowMs : 0);
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** True with probability errorProb: the caller should then answer 500. */
    public boolean shouldFail() {
        return roll(errorProb);
    }

    public void incident(double errorRate, double slowRate) {
        errorProb = clamp(errorRate);
        slowProb = clamp(slowRate);
    }

    public void reset() {
        errorProb = baseErrorProb;
        slowProb = baseSlowProb;
    }

    public double getErrorProb() {
        return errorProb;
    }

    public double getSlowProb() {
        return slowProb;
    }

    private static boolean roll(double probability) {
        return ThreadLocalRandom.current().nextDouble() < probability;
    }

    private static double clamp(double p) {
        return Math.max(0.0, Math.min(1.0, p));
    }
}
