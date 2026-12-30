package dev.tickchain.core;

import java.util.Random;

/** Produces a fresh, bounded delay for every accepted duplicate input. */
public final class DelayGenerator {
    private final Random random;

    public DelayGenerator() {
        this(new Random());
    }

    /** Seeded constructor for deterministic tests. */
    public DelayGenerator(Random random) {
        if (random == null) {
            throw new IllegalArgumentException("random");
        }
        this.random = random;
    }

    /**
     * Returns an integer delay in the inclusive range 0..50. Randomized settings are sampled
     * freshly on every call; fixed settings return the configured fixed delay.
     */
    public int nextDelayMillis(TickChainConfig.DelaySettings settings) {
        settings.normalize();
        int delay;
        if (!settings.usesRandomDelay()) {
            delay = settings.fixedDelayMs;
        } else if (settings.minDelayMs == settings.maxDelayMs) {
            delay = settings.minDelayMs;
        } else {
            delay = settings.minDelayMs + random.nextInt(settings.maxDelayMs - settings.minDelayMs + 1);
        }
        return TickChainConfig.clamp(delay, TickChainConfig.MIN_DELAY_MS, TickChainConfig.ABSOLUTE_MAX_DELAY_MS);
    }
}
