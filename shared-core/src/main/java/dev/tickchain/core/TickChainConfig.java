package dev.tickchain.core;

/**
 * Complete TickChain configuration. This is a plain mutable model used by the core, the GUI,
 * the HUD and the properties-backed store. Delays are client-side target delays in milliseconds.
 */
public final class TickChainConfig {
    public static final int ABSOLUTE_MAX_DELAY_MS = 50;
    public static final int MIN_DELAY_MS = 0;
    public static final int DEFAULT_MIN_DELAY_MS = 18;
    public static final int DEFAULT_MAX_DELAY_MS = 35;
    public static final int DEFAULT_FIXED_DELAY_MS = 25;

    public static final int AXE_HISTORY_MIN_MS = 100;
    public static final int AXE_HISTORY_MAX_MS = 3000;
    public static final int DEFAULT_AXE_HISTORY_MS = 1000;
    public static final int ACTIVATION_MIN_MS = 250;
    public static final int ACTIVATION_MAX_MS = 5000;
    public static final int DEFAULT_ACTIVATION_MS = 1500;

    /** Master switch. When false no input is armed, scheduled or dispatched. */
    public boolean enabled = true;
    /** Independent per-button switches. They are also shown on the General page. */
    public boolean leftEnabled = true;
    public boolean rightEnabled = true;

    public int axeHistoryMs = DEFAULT_AXE_HISTORY_MS;
    public int activationMs = DEFAULT_ACTIVATION_MS;

    public final DelaySettings left = DelaySettings.defaults();
    public final DelaySettings right = DelaySettings.defaults();

    public boolean hudEnabled = true;
    public boolean hudShowActivation = true;
    public boolean hudShowRemaining = true;
    public boolean hudShowDelay = true;
    public HudPosition hudPosition = HudPosition.TOP_LEFT;

    public static TickChainConfig defaults() {
        TickChainConfig config = new TickChainConfig();
        config.normalize();
        return config;
    }

    /** Clamp every value into a valid range and repair crossed minimum/maximum pairs. */
    public void normalize() {
        axeHistoryMs = clamp(axeHistoryMs, AXE_HISTORY_MIN_MS, AXE_HISTORY_MAX_MS);
        activationMs = clamp(activationMs, ACTIVATION_MIN_MS, ACTIVATION_MAX_MS);
        left.normalize();
        right.normalize();
        if (hudPosition == null) {
            hudPosition = HudPosition.TOP_LEFT;
        }
    }

    /** True only when a left click may arm and duplicate with the current switches. */
    public boolean isLeftDuplicationActive() {
        return enabled && leftEnabled;
    }

    public boolean isRightDuplicationActive() {
        return enabled && rightEnabled;
    }

    /** Copy used by tests and by callers that need an isolated snapshot. */
    public TickChainConfig copy() {
        TickChainConfig copy = new TickChainConfig();
        copy.enabled = enabled;
        copy.leftEnabled = leftEnabled;
        copy.rightEnabled = rightEnabled;
        copy.axeHistoryMs = axeHistoryMs;
        copy.activationMs = activationMs;
        copy.left.copyFrom(left);
        copy.right.copyFrom(right);
        copy.hudEnabled = hudEnabled;
        copy.hudShowActivation = hudShowActivation;
        copy.hudShowRemaining = hudShowRemaining;
        copy.hudShowDelay = hudShowDelay;
        copy.hudPosition = hudPosition;
        copy.normalize();
        return copy;
    }

    public static int clamp(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }

    /** Timing settings for one mouse button. Left and right each own an instance. */
    public static final class DelaySettings {
        /** When false, or when fixedMode is true, fixedDelayMs is used. */
        public boolean randomized = true;
        public int minDelayMs = DEFAULT_MIN_DELAY_MS;
        public int maxDelayMs = DEFAULT_MAX_DELAY_MS;
        /** Explicit override that forces fixed timing even while randomized is enabled. */
        public boolean fixedMode = false;
        public int fixedDelayMs = DEFAULT_FIXED_DELAY_MS;

        public static DelaySettings defaults() {
            DelaySettings settings = new DelaySettings();
            settings.normalize();
            return settings;
        }

        public void normalize() {
            minDelayMs = clamp(minDelayMs, MIN_DELAY_MS, ABSOLUTE_MAX_DELAY_MS);
            maxDelayMs = clamp(maxDelayMs, MIN_DELAY_MS, ABSOLUTE_MAX_DELAY_MS);
            if (minDelayMs > maxDelayMs) {
                maxDelayMs = minDelayMs;
            }
            fixedDelayMs = clamp(fixedDelayMs, MIN_DELAY_MS, ABSOLUTE_MAX_DELAY_MS);
        }

        /** Effective mode after applying both the randomized switch and the fixed override. */
        public boolean usesRandomDelay() {
            return randomized && !fixedMode;
        }

        public int fixedOrMinDelayMs() {
            return usesRandomDelay() ? minDelayMs : fixedDelayMs;
        }

        public void copyFrom(DelaySettings other) {
            randomized = other.randomized;
            minDelayMs = other.minDelayMs;
            maxDelayMs = other.maxDelayMs;
            fixedMode = other.fixedMode;
            fixedDelayMs = other.fixedDelayMs;
        }

        /** Compact label used by HUD and GUI summaries. Always ends with " ms". */
        public String summary() {
            if (usesRandomDelay()) {
                return minDelayMs == maxDelayMs ? minDelayMs + " ms" : minDelayMs + "-" + maxDelayMs + " ms";
            }
            return fixedDelayMs + " ms";
        }

        public String modeLabel() {
            return usesRandomDelay() ? "Random" : "Fixed";
        }
    }
}
