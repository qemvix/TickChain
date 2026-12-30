package dev.tickchain.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TickChainCoreTest {
    private static final long MS = 1_000_000L;

    @Test
    void defaultsMatchSpecification() {
        TickChainConfig config = TickChainConfig.defaults();
        assertTrue(config.enabled);
        assertTrue(config.leftEnabled);
        assertTrue(config.rightEnabled);
        assertEquals(1000, config.axeHistoryMs);
        assertEquals(1500, config.activationMs);
        for (TickChainConfig.DelaySettings delay : new TickChainConfig.DelaySettings[]{config.left, config.right}) {
            assertTrue(delay.randomized);
            assertFalse(delay.fixedMode);
            assertEquals(18, delay.minDelayMs);
            assertEquals(35, delay.maxDelayMs);
            assertEquals(25, delay.fixedDelayMs);
        }
        assertEquals(50, TickChainConfig.ABSOLUTE_MAX_DELAY_MS);
        assertTrue(config.hudEnabled);
        assertEquals(HudPosition.TOP_LEFT, config.hudPosition);
    }

    @Test
    void normalizePreventsInvalidTiming() {
        TickChainConfig config = new TickChainConfig();
        config.axeHistoryMs = -50;
        config.activationMs = 999_999;
        config.left.minDelayMs = 80;
        config.left.maxDelayMs = 10;
        config.left.fixedDelayMs = -4;
        config.right.minDelayMs = -20;
        config.right.maxDelayMs = 900;
        config.right.fixedDelayMs = 120;
        config.hudPosition = null;
        config.normalize();

        assertEquals(TickChainConfig.AXE_HISTORY_MIN_MS, config.axeHistoryMs);
        assertEquals(TickChainConfig.ACTIVATION_MAX_MS, config.activationMs);
        assertEquals(50, config.left.minDelayMs);
        assertEquals(50, config.left.maxDelayMs);
        assertEquals(0, config.left.fixedDelayMs);
        assertEquals(0, config.right.minDelayMs);
        assertEquals(50, config.right.maxDelayMs);
        assertEquals(50, config.right.fixedDelayMs);
        assertEquals(HudPosition.TOP_LEFT, config.hudPosition);
    }

    @Test
    void effectiveModeHonoursRandomizedAndFixedOverride() {
        TickChainConfig.DelaySettings delay = TickChainConfig.DelaySettings.defaults();
        assertTrue(delay.usesRandomDelay());
        delay.fixedMode = true;
        assertFalse(delay.usesRandomDelay());
        assertEquals(25, delay.fixedOrMinDelayMs());
        delay.fixedMode = false;
        delay.randomized = false;
        assertFalse(delay.usesRandomDelay());
        assertEquals(25, delay.fixedOrMinDelayMs());
    }

    @Test
    void delayGeneratorStaysInRangeAndIsRandom() {
        TickChainConfig.DelaySettings delay = TickChainConfig.DelaySettings.defaults();
        DelayGenerator generator = new DelayGenerator(new Random(123456789L));
        Set<Integer> observed = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            int value = generator.nextDelayMillis(delay);
            assertTrue(value >= 18 && value <= 35, "delay out of range: " + value);
            observed.add(value);
        }
        assertTrue(observed.size() >= 12, "randomized delays should not be constant");
        assertEquals(18, observed.size());
    }

    @Test
    void delayGeneratorHonoursFixedModesAndHardLimit() {
        TickChainConfig.DelaySettings delay = TickChainConfig.DelaySettings.defaults();
        delay.fixedMode = true;
        delay.fixedDelayMs = 31;
        DelayGenerator generator = new DelayGenerator(new Random(7L));
        for (int i = 0; i < 100; i++) {
            assertEquals(31, generator.nextDelayMillis(delay));
        }
        delay.fixedMode = false;
        delay.randomized = false;
        delay.fixedDelayMs = 12;
        for (int i = 0; i < 100; i++) {
            assertEquals(12, generator.nextDelayMillis(delay));
        }
        delay.randomized = true;
        delay.minDelayMs = 60;
        delay.maxDelayMs = 500;
        for (int i = 0; i < 100; i++) {
            assertEquals(50, generator.nextDelayMillis(delay));
        }
        delay.minDelayMs = 20;
        delay.maxDelayMs = 20;
        assertEquals(20, generator.nextDelayMillis(delay));
    }

    @Test
    void activationRefreshesAndExpiresFromLastAxeSighting() {
        ActivationTracker tracker = new ActivationTracker();
        assertFalse(tracker.isArmed(0L));
        tracker.update(false, 0L, 1000, 1500);
        assertFalse(tracker.isArmed(0L));

        tracker.update(true, 1000 * MS, 1000, 1500);
        assertTrue(tracker.isArmed(1000 * MS));
        assertTrue(tracker.isArmed(2499 * MS));
        assertEquals(1, tracker.remainingMillis(2500 * MS - 1));
        assertFalse(tracker.isArmed(2500 * MS));
        assertEquals(0, tracker.remainingMillis(2500 * MS));

        tracker.update(true, 1400 * MS, 1000, 1500);
        assertEquals(1400 * MS, tracker.lastAxeNanos());
        assertTrue(tracker.isArmed(2899 * MS));
        assertFalse(tracker.isArmed(2900 * MS));
        assertEquals(1500, tracker.remainingMillis(1400 * MS));

        tracker.reset();
        assertFalse(tracker.isArmed(1400 * MS));
        assertFalse(tracker.hasSeenAxe());
    }

    @Test
    void longerAxeHistoryKeepsRecentlySeenAxeQualified() {
        ActivationTracker tracker = new ActivationTracker();
        tracker.update(true, 0L, 2000, 500);
        assertTrue(tracker.isArmed(1999 * MS));
        assertFalse(tracker.isArmed(2000 * MS));
    }

    @Test
    void schedulerTracksLeftAndRightIndependently() {
        DualInputScheduler scheduler = new DualInputScheduler();
        long t0 = 5_000_000_000L;
        assertTrue(scheduler.schedule(DualInputScheduler.Channel.LEFT, 18, t0));
        assertTrue(scheduler.isPending(DualInputScheduler.Channel.LEFT));
        assertFalse(scheduler.isPending(DualInputScheduler.Channel.RIGHT));
        assertFalse(scheduler.schedule(DualInputScheduler.Channel.LEFT, 30, t0 + MS), "one pending per button");
        assertTrue(scheduler.schedule(DualInputScheduler.Channel.RIGHT, 35, t0 + MS));

        assertEquals(0, scheduler.poll(t0 + 17 * MS, 50));
        assertEquals(DualInputScheduler.DUE_LEFT, scheduler.poll(t0 + 18 * MS, 50));
        assertFalse(scheduler.isPending(DualInputScheduler.Channel.LEFT));
        assertTrue(scheduler.isPending(DualInputScheduler.Channel.RIGHT));
        assertEquals(0, scheduler.poll(t0 + 18 * MS, 50), "a due input fires only once");
        assertEquals(DualInputScheduler.DUE_RIGHT, scheduler.poll(t0 + 36 * MS, 50));
        assertFalse(scheduler.hasPending());
    }

    @Test
    void schedulerNeverFiresPastFiftyMillisecondDeadline() {
        DualInputScheduler scheduler = new DualInputScheduler();
        long t0 = 100 * MS;
        assertTrue(scheduler.schedule(DualInputScheduler.Channel.LEFT, 35, t0));
        assertEquals(DualInputScheduler.DUE_LEFT, scheduler.poll(t0 + 35 * MS, 50));
        assertTrue(scheduler.schedule(DualInputScheduler.Channel.LEFT, 50, t0));
        assertEquals(DualInputScheduler.EXPIRED_LEFT, scheduler.poll(t0 + 51 * MS, 50));
        assertFalse(scheduler.isPending(DualInputScheduler.Channel.LEFT));
        assertEquals(0, scheduler.poll(t0 + 52 * MS, 50));

        assertTrue(scheduler.schedule(DualInputScheduler.Channel.RIGHT, 35, t0));
        assertEquals(DualInputScheduler.DUE_RIGHT, scheduler.poll(t0 + 50 * MS, 50), "exactly 50 ms is still allowed");
    }

    @Test
    void schedulerClampsDelayAndSupportsCancellation() {
        DualInputScheduler scheduler = new DualInputScheduler();
        assertTrue(scheduler.schedule(DualInputScheduler.Channel.LEFT, 999, 0L));
        assertEquals(50, scheduler.delayMs(DualInputScheduler.Channel.LEFT));
        assertTrue(scheduler.schedule(DualInputScheduler.Channel.RIGHT, -20, 0L));
        assertEquals(0, scheduler.delayMs(DualInputScheduler.Channel.RIGHT));
        assertEquals(DualInputScheduler.DUE_RIGHT, scheduler.poll(0L, 50));
        scheduler.cancel(DualInputScheduler.Channel.LEFT);
        assertFalse(scheduler.isPending(DualInputScheduler.Channel.LEFT));
        assertEquals(0, scheduler.poll(1_000 * MS, 50));
    }

    @Test
    void configStoreRoundTripsAndNormalizes(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("nested").resolve("tickchain.properties");
        ConfigStore store = new ConfigStore(file);
        TickChainConfig original = TickChainConfig.defaults();
        original.enabled = false;
        original.leftEnabled = false;
        original.rightEnabled = true;
        original.axeHistoryMs = 1350;
        original.activationMs = 2250;
        original.left.randomized = false;
        original.left.minDelayMs = 12;
        original.left.maxDelayMs = 40;
        original.left.fixedMode = true;
        original.left.fixedDelayMs = 29;
        original.right.fixedDelayMs = 44;
        original.hudEnabled = false;
        original.hudShowActivation = false;
        original.hudShowRemaining = false;
        original.hudShowDelay = false;
        original.hudPosition = HudPosition.BOTTOM_RIGHT;

        assertTrue(store.save(original), store.lastError());
        assertTrue(Files.isRegularFile(file));
        TickChainConfig loaded = store.load();
        assertEquals(original.enabled, loaded.enabled);
        assertEquals(original.leftEnabled, loaded.leftEnabled);
        assertEquals(original.rightEnabled, loaded.rightEnabled);
        assertEquals(1350, loaded.axeHistoryMs);
        assertEquals(2250, loaded.activationMs);
        assertEquals(false, loaded.left.randomized);
        assertEquals(12, loaded.left.minDelayMs);
        assertEquals(40, loaded.left.maxDelayMs);
        assertEquals(true, loaded.left.fixedMode);
        assertEquals(29, loaded.left.fixedDelayMs);
        assertEquals(44, loaded.right.fixedDelayMs);
        assertEquals(false, loaded.hudEnabled);
        assertEquals(false, loaded.hudShowActivation);
        assertEquals(false, loaded.hudShowRemaining);
        assertEquals(false, loaded.hudShowDelay);
        assertEquals(HudPosition.BOTTOM_RIGHT, loaded.hudPosition);
        assertTrue(store.lastError() == null);

        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertTrue(text.contains("left.min_delay.ms=12"));
        assertTrue(text.contains("hud.position=bottom_right"));
    }

    @Test
    void configStoreFallsBackOnMissingOrCorruptFiles(@TempDir Path directory) throws IOException {
        ConfigStore missing = new ConfigStore(directory.resolve("missing.properties"));
        TickChainConfig defaults = missing.load();
        assertNotNull(defaults);
        assertEquals(1500, defaults.activationMs);
        assertEquals("top_left", defaults.hudPosition.id());
        assertTrue(missing.save(defaults), missing.lastError());
        assertTrue(missing.lastError() == null);
        assertTrue(Files.isRegularFile(missing.file()));

        Path corrupt = directory.resolve("corrupt.properties");
        Files.write(corrupt, new byte[]{(byte) 0xff, (byte) 0xfe, (byte) 0x00, (byte) 0x80});
        ConfigStore corruptStore = new ConfigStore(corrupt);
        TickChainConfig fallback = corruptStore.load();
        assertEquals(TickChainConfig.defaults().activationMs, fallback.activationMs);
        assertNotNull(corruptStore.lastError());

        Path badValues = directory.resolve("bad.properties");
        Files.write(badValues, ("enabled=maybe\nleft.min_delay.ms=99\nleft.max_delay.ms=3\n"
                + "right.fixed_delay.ms=not-a-number\naxe.history.ms=-999\nhud.position=everywhere\n")
                .getBytes(StandardCharsets.UTF_8));
        TickChainConfig normalized = new ConfigStore(badValues).load();
        assertTrue(normalized.enabled);
        assertEquals(50, normalized.left.minDelayMs);
        assertEquals(50, normalized.left.maxDelayMs);
        assertEquals(25, normalized.right.fixedDelayMs);
        assertEquals(100, normalized.axeHistoryMs);
        assertEquals(HudPosition.TOP_LEFT, normalized.hudPosition);
    }
}
