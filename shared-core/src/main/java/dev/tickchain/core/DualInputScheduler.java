package dev.tickchain.core;

/**
 * A two-channel, allocation-free scheduler for one pending duplicate per mouse button.
 * All methods are expected to be called from the client thread with a monotonic nanosecond clock.
 */
public final class DualInputScheduler {
    public static final int DUE_LEFT = 1;
    public static final int DUE_RIGHT = 2;
    public static final int EXPIRED_LEFT = 4;
    public static final int EXPIRED_RIGHT = 8;

    public enum Channel {
        LEFT(0), RIGHT(1);

        private final int index;

        Channel(int index) {
            this.index = index;
        }
    }

    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final boolean[] active = new boolean[2];
    private final long[] startedNanos = new long[2];
    private final long[] dueNanos = new long[2];
    private final int[] delayMs = new int[2];
    private long sequence;

    /**
     * Schedules one duplicate unless this channel already has a pending input. The delay is
     * clamped to 0..50 ms. Returns true when a new input was accepted.
     */
    public boolean schedule(Channel channel, int delay, long nowNanos) {
        int index = channel.index;
        if (active[index]) {
            return false;
        }
        int boundedDelay = TickChainConfig.clamp(delay, 0, TickChainConfig.ABSOLUTE_MAX_DELAY_MS);
        active[index] = true;
        startedNanos[index] = nowNanos;
        delayMs[index] = boundedDelay;
        dueNanos[index] = nowNanos + boundedDelay * NANOS_PER_MILLI;
        sequence++;
        return true;
    }

    /**
     * Marks due and hard-deadline-expired inputs as inactive and reports them as a bitmask of
     * DUE_* / EXPIRED_* flags. An input is due when target time is reached; it is expired when
     * it is being polled later than the absolute maximum after its start, and must not execute.
     * At most two flags for the same channel can never be returned together.
     */
    public int poll(long nowNanos, int absoluteMaxDelayMs) {
        int maxMs = TickChainConfig.clamp(absoluteMaxDelayMs, 0, TickChainConfig.ABSOLUTE_MAX_DELAY_MS);
        long maxNanos = maxMs * NANOS_PER_MILLI;
        int result = 0;
        for (int i = 0; i < active.length; i++) {
            if (!active[i]) {
                continue;
            }
            long elapsed = nowNanos - startedNanos[i];
            if (elapsed > maxNanos) {
                active[i] = false;
                result |= (i == 0 ? EXPIRED_LEFT : EXPIRED_RIGHT);
            } else if (nowNanos >= dueNanos[i]) {
                active[i] = false;
                result |= (i == 0 ? DUE_LEFT : DUE_RIGHT);
            }
        }
        return result;
    }

    public boolean isPending(Channel channel) {
        return active[channel.index];
    }

    public boolean hasPending() {
        return active[0] || active[1];
    }

    public int delayMs(Channel channel) {
        return delayMs[channel.index];
    }

    public long startedNanos(Channel channel) {
        return startedNanos[channel.index];
    }

    /** Delay of the most recently accepted input, regardless of channel; -1 when none yet. */
    public int lastScheduledDelayMs() {
        int best = -1;
        long bestStarted = Long.MIN_VALUE;
        for (int i = 0; i < active.length; i++) {
            if (active[i] && startedNanos[i] > bestStarted) {
                bestStarted = startedNanos[i];
                best = delayMs[i];
            }
        }
        return best;
    }

    public long sequence() {
        return sequence;
    }

    public void cancel(Channel channel) {
        active[channel.index] = false;
    }

    public void clear() {
        active[0] = false;
        active[1] = false;
    }
}
