package dev.tickchain.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.tickchain.core.DualInputScheduler.Channel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.Test;

/** JUnit 4 cover for the shared core inside the independent Java 8 / ForgeGradle 2.1 module. */
public class TickChainLegacyCoreTest {
    private static final long MS = 1_000_000L;

    @Test
    public void schedulerClampsAndExpiresLateInputs() {
        DualInputScheduler scheduler = new DualInputScheduler();
        assertTrue(scheduler.schedule(Channel.LEFT, 80, 0L));
        assertEquals(50, scheduler.delayMs(Channel.LEFT));
        assertEquals(DualInputScheduler.DUE_LEFT, scheduler.poll(50 * MS, 50));
        assertFalse(scheduler.isPending(Channel.LEFT));

        assertTrue(scheduler.schedule(Channel.RIGHT, 10, 100 * MS));
        assertEquals(DualInputScheduler.EXPIRED_RIGHT, scheduler.poll(151 * MS, 50));
        assertFalse(scheduler.isPending(Channel.RIGHT));
    }

    @Test
    public void schedulerRejectsStackingOnOneChannelButAllowsTheOther() {
        DualInputScheduler scheduler = new DualInputScheduler();
        assertTrue(scheduler.schedule(Channel.LEFT, 20, 0L));
        assertFalse(scheduler.schedule(Channel.LEFT, 20, 1 * MS));
        assertTrue(scheduler.schedule(Channel.RIGHT, 30, 2 * MS));
        assertEquals(2, scheduler.sequence());
        assertEquals(DualInputScheduler.DUE_LEFT | DualInputScheduler.DUE_RIGHT, scheduler.poll(32 * MS, 50));
    }

    @Test
    public void expiredChannelReportsExpiryNotDue() {
        DualInputScheduler scheduler = new DualInputScheduler();
        assertTrue(scheduler.schedule(Channel.LEFT, 20, 0L));
        assertEquals(DualInputScheduler.EXPIRED_LEFT, scheduler.poll(51 * MS, 50));
        assertFalse(scheduler.isPending(Channel.LEFT));
    }

    @Test
    public void configNormalizesCrossedRangesAndLimits() {
        TickChainConfig config = new TickChainConfig();
        config.axeHistoryMs = 1;
        config.activationMs = 999999;
        config.left.minDelayMs = 70;
        config.left.maxDelayMs = 5;
        config.right.fixedDelayMs = 100;
        config.normalize();
        assertEquals(100, config.axeHistoryMs);
        assertEquals(5000, config.activationMs);
        assertEquals(50, config.left.minDelayMs);
        assertEquals(50, config.left.maxDelayMs);
        assertEquals(50, config.right.fixedDelayMs);
        assertEquals("50 ms", config.left.summary());
    }

    @Test
    public void activationOutlastsAxeAndResetsExplicitly() {
        ActivationTracker tracker = new ActivationTracker();
        tracker.update(true, 0L, 1000, 1500);
        assertTrue(tracker.isArmed(1499 * MS));
        assertEquals(1L, tracker.remainingMillis(1499 * MS));
        assertFalse(tracker.isArmed(1500 * MS));
        tracker.reset();
        assertFalse(tracker.hasSeenAxe());
    }

    @Test
    public void delayGeneratorStaysInsideConfiguredRange() {
        TickChainConfig.DelaySettings settings = new TickChainConfig.DelaySettings();
        settings.randomized = true;
        settings.fixedMode = false;
        settings.minDelayMs = 18;
        settings.maxDelayMs = 35;
        DelayGenerator generator = new DelayGenerator(new Random(42L));
        for (int i = 0; i < 500; i++) {
            int delay = generator.nextDelayMillis(settings);
            assertTrue(delay >= 18 && delay <= 35);
        }
        settings.fixedMode = true;
        settings.fixedDelayMs = 25;
        assertEquals(25, generator.nextDelayMillis(settings));
    }

    @Test
    public void configStoreRoundTripsProperties() throws Exception {
        Path file = Files.createTempFile("tickchain-legacy-test", ".properties");
        try {
            ConfigStore store = new ConfigStore(file);
            TickChainConfig config = TickChainConfig.defaults();
            config.enabled = false;
            config.leftEnabled = false;
            config.rightEnabled = true;
            config.axeHistoryMs = 1250;
            config.activationMs = 2250;
            config.left.randomized = false;
            config.left.fixedMode = true;
            config.left.fixedDelayMs = 12;
            config.right.minDelayMs = 20;
            config.right.maxDelayMs = 40;
            config.hudEnabled = false;
            config.hudShowRemaining = false;
            config.hudPosition = HudPosition.BOTTOM_RIGHT;
            assertTrue(store.save(config));

            TickChainConfig loaded = new ConfigStore(file).load();
            assertEquals(false, loaded.enabled);
            assertEquals(false, loaded.leftEnabled);
            assertEquals(true, loaded.rightEnabled);
            assertEquals(1250, loaded.axeHistoryMs);
            assertEquals(2250, loaded.activationMs);
            assertEquals(12, loaded.left.fixedDelayMs);
            assertEquals(false, loaded.left.usesRandomDelay());
            assertEquals(20, loaded.right.minDelayMs);
            assertEquals(40, loaded.right.maxDelayMs);
            assertEquals(false, loaded.hudEnabled);
            assertEquals(false, loaded.hudShowRemaining);
            assertEquals(HudPosition.BOTTOM_RIGHT, loaded.hudPosition);
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
