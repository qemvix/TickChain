package dev.tickchain.core;

/**
 * Pure, clock-injected axe activation state.
 *
 * <p>Every time an axe is observed its timestamp is recorded and the activation window is
 * refreshed. The window lasts for {@code max(activationMs, axeHistoryMs)} from that last
 * sighting: the activation duration outlasts the axe, while a longer axe-history setting keeps a
 * recently seen axe qualifying for arming. Switching away never clears the state early.</p>
 */
public final class ActivationTracker {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private boolean hasSeenAxe;
    private long lastAxeNanos;
    private long armedUntilNanos;

    /**
     * Feed the current main-hand observation. Call as soon as the held item may have changed and
     * at least once per client tick.
     */
    public void update(boolean holdingAxe, long nowNanos, int axeHistoryMs, int activationMs) {
        if (!holdingAxe) {
            return;
        }
        hasSeenAxe = true;
        lastAxeNanos = nowNanos;
        int effectiveMs = Math.max(axeHistoryMs, activationMs);
        effectiveMs = TickChainConfig.clamp(effectiveMs, 0, 60_000);
        armedUntilNanos = nowNanos + effectiveMs * NANOS_PER_MILLI;
    }

    public boolean isArmed(long nowNanos) {
        return hasSeenAxe && nowNanos < armedUntilNanos;
    }

    /** Remaining armed time rounded up to whole milliseconds; zero when not armed. */
    public long remainingMillis(long nowNanos) {
        if (!isArmed(nowNanos)) {
            return 0L;
        }
        long remainingNanos = armedUntilNanos - nowNanos;
        return (remainingNanos + NANOS_PER_MILLI - 1L) / NANOS_PER_MILLI;
    }

    public boolean hasSeenAxe() {
        return hasSeenAxe;
    }

    public long lastAxeNanos() {
        return lastAxeNanos;
    }

    public long armedUntilNanos() {
        return armedUntilNanos;
    }

    public void reset() {
        hasSeenAxe = false;
        lastAxeNanos = 0L;
        armedUntilNanos = 0L;
    }
}
