package dev.tickchain;

import com.mojang.blaze3d.platform.InputConstants;
import dev.tickchain.core.ActivationTracker;
import dev.tickchain.core.ConfigStore;
import dev.tickchain.core.DelayGenerator;
import dev.tickchain.core.DualInputScheduler;
import dev.tickchain.core.DualInputScheduler.Channel;
import dev.tickchain.core.HudPosition;
import dev.tickchain.core.TickChainConfig;
import dev.tickchain.gui.TickChainConfigScreen;
import dev.tickchain.mixin.KeyMappingAccessor;
import dev.tickchain.mixin.MinecraftInvoker;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.sdl.SDLKeycode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Minecraft 26.3 runtime adapter for TickChain.
 *
 * <p>All mutable state is touched on the client thread. The pure timing logic lives in
 * shared-core; this class only bridges live Minecraft state, the delayed input dispatch and the
 * safety rules. The second input is fired through the same private vanilla startAttack /
 * startUseItem routines used by handleKeybinds, after the configured delay, and always reads the
 * current selected item and hit result at that moment.</p>
 */
public final class TickChainRuntime {
    public static final String MOD_ID = "tickchain";
    public static final Logger LOGGER = LoggerFactory.getLogger("TickChain");
    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final long LAST_DELAY_DISPLAY_NANOS = 3_000L * NANOS_PER_MILLI;

    private static volatile TickChainRuntime instance;

    private final TickChainConfig config;
    private final ConfigStore store;
    private final ActivationTracker activation = new ActivationTracker();
    private final DualInputScheduler scheduler = new DualInputScheduler();
    private final DelayGenerator delayGenerator = new DelayGenerator();
    private final Identifier hudId = Identifier.fromNamespaceAndPath(MOD_ID, "status");

    private KeyMapping openMenuKey;
    private ClientLevel trackedLevel;
    private LocalPlayer trackedPlayer;

    private boolean physicalLeftPending;
    private boolean physicalRightPending;
    private boolean dispatching;

    private Channel lastDelayChannel = Channel.LEFT;
    private int lastDelayMs = -1;
    private long lastDelayAtNanos = Long.MIN_VALUE;
    private String delaySummary = "";

    private long acceptedCount;
    private long dispatchedCount;
    private long expiredCount;
    private long cancelledCount;
    private String lastStopReason = "none";

    private TickChainRuntime(TickChainConfig config, ConfigStore store) {
        this.config = config;
        this.store = store;
        refreshDelaySummary();
    }

    /** Creates, loads and publishes the singleton runtime before any mixin can see game input. */
    public static TickChainRuntime initialize(ConfigStore store) {
        TickChainConfig config = store.load();
        if (store.lastError() != null) {
            LOGGER.warn("TickChain config load issue: {}", store.lastError());
        }
        TickChainRuntime runtime = new TickChainRuntime(config, store);
        instance = runtime;
        return runtime;
    }

    public static TickChainRuntime getInstance() {
        return instance;
    }

    public TickChainConfig config() {
        return config;
    }

    public ConfigStore store() {
        return store;
    }

    public Identifier hudId() {
        return hudId;
    }

    /** Registers the rebindable Right Shift menu key with Minecraft's Controls screen. */
    public void registerKeyBinding() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        openMenuKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.tickchain.open_menu", InputConstants.Type.KEYBOARD, SDLKeycode.SDLK_RSHIFT, category));
    }

    public KeyMapping openMenuKey() {
        return openMenuKey;
    }

    /** Saves immediately. Called by every control in the configuration screen. */
    public boolean saveConfig() {
        refreshDelaySummary();
        boolean saved = store.save(config);
        if (!saved) {
            LOGGER.warn("TickChain config save issue: {}", store.lastError());
        }
        return saved;
    }

    private void refreshDelaySummary() {
        delaySummary = "L " + config.left.summary() + " | R " + config.right.summary();
    }

    // ---------------------------------------------------------------------
    // Axe arming
    // ---------------------------------------------------------------------

    private static boolean isAxe(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.typeHolder().is(ItemTags.AXES);
    }

    private void observeMainHand(Minecraft minecraft, long nowNanos) {
        LocalPlayer player = minecraft.player;
        if (!config.enabled || player == null || minecraft.level == null || player.isDeadOrDying()) {
            activation.reset();
            return;
        }
        activation.update(isAxe(player.getMainHandItem()), nowNanos, config.axeHistoryMs, config.activationMs);
    }

    public boolean isArmed(long nowNanos) {
        return config.enabled && activation.isArmed(nowNanos);
    }

    public long remainingActivationMs(long nowNanos) {
        return isArmed(nowNanos) ? activation.remainingMillis(nowNanos) : 0L;
    }

    // ---------------------------------------------------------------------
    // Physical press capture (called from MouseHandler mixin)
    // ---------------------------------------------------------------------

    /**
     * Called only when a real mouse press passes the screen/overlay checks in onButton and is
     * about to be queued into KeyMapping. Synthetic dispatches never pass through here.
     */
    public void onPhysicalPress(Minecraft minecraft, int mouseButton) {
        long nowNanos = System.nanoTime();
        observeMainHand(minecraft, nowNanos);
        boolean armed = isArmed(nowNanos);
        if (mouseButton == InputConstants.MOUSE_BUTTON_LEFT) {
            physicalLeftPending = armed && config.leftEnabled;
        } else if (mouseButton == InputConstants.MOUSE_BUTTON_RIGHT) {
            physicalRightPending = armed && config.rightEnabled;
        }
    }

    // ---------------------------------------------------------------------
    // Primary dispatch hooks (called from Minecraft.handleKeybinds redirects)
    // ---------------------------------------------------------------------

    /** Invoked immediately after a vanilla primary attack attempt in handleKeybinds. */
    public void onPrimaryAttack(Minecraft minecraft, boolean executed) {
        if (!physicalLeftPending) {
            return;
        }
        physicalLeftPending = false;
        if (executed) {
            scheduleDuplicate(minecraft, Channel.LEFT, System.nanoTime());
        }
    }

    /** Invoked immediately after a vanilla primary use attempt in handleKeybinds. */
    public void onPrimaryUse(Minecraft minecraft) {
        if (!physicalRightPending) {
            return;
        }
        physicalRightPending = false;
        scheduleDuplicate(minecraft, Channel.RIGHT, System.nanoTime());
    }

    private void scheduleDuplicate(Minecraft minecraft, Channel channel, long nowNanos) {
        if (dispatching || !canUseGameInput(minecraft) || minecraft.player == null) {
            return;
        }
        observeMainHand(minecraft, nowNanos);
        boolean channelEnabled = channel == Channel.LEFT ? config.isLeftDuplicationActive() : config.isRightDuplicationActive();
        if (!channelEnabled || !activation.isArmed(nowNanos)) {
            return;
        }
        TickChainConfig.DelaySettings delaySettings = channel == Channel.LEFT ? config.left : config.right;
        int delayMs = delayGenerator.nextDelayMillis(delaySettings);
        if (!scheduler.schedule(channel, delayMs, nowNanos)) {
            // One pending duplicate per button prevents held buttons / click spam from stacking.
            return;
        }
        acceptedCount++;
        lastDelayMs = delayMs;
        lastDelayChannel = channel;
        lastDelayAtNanos = nowNanos;
    }

    // ---------------------------------------------------------------------
    // Delayed second input dispatch
    // ---------------------------------------------------------------------

    private static boolean canUseGameInput(Minecraft minecraft) {
        return minecraft.player != null
                && minecraft.level != null
                && minecraft.gameMode != null
                && minecraft.gui.screen() == null
                && minecraft.gui.overlay() == null
                && minecraft.isWindowActive();
    }

    private boolean playerUsable(Minecraft minecraft) {
        return canUseGameInput(minecraft)
                && !minecraft.player.isDeadOrDying()
                && !minecraft.player.isRemoved();
    }

    /** Called from Minecraft.runTick immediately after queued SDL input callbacks have run. */
    public void dispatchDue(Minecraft minecraft) {
        if (dispatching || !scheduler.hasPending()) {
            return;
        }
        long nowNanos = System.nanoTime();
        if (!checkLifecycle(minecraft, nowNanos, true)) {
            cancelTransient("unsafe client state", nowNanos);
            return;
        }
        if (!config.enabled) {
            cancelTransient("master switch disabled", nowNanos);
            return;
        }
        observeMainHand(minecraft, nowNanos);
        if (!activation.isArmed(nowNanos)) {
            cancelTransient("activation expired", nowNanos);
            return;
        }
        if (isQueued(minecraft.options.keyInventory) || isQueued(minecraft.options.keyChat)
                || (openMenuKey != null && isQueued(openMenuKey))) {
            // These keys open a screen during the coming tick. Cancel now so the pending input
            // can never fire ahead of a GUI that the player already requested.
            cancelTransient("gui key queued", nowNanos);
            return;
        }

        int plan = scheduler.poll(nowNanos, TickChainConfig.ABSOLUTE_MAX_DELAY_MS);
        if (plan == 0) {
            return;
        }
        if ((plan & (DualInputScheduler.EXPIRED_LEFT | DualInputScheduler.EXPIRED_RIGHT)) != 0) {
            expiredCount++;
            lastStopReason = "50 ms deadline missed";
            LOGGER.debug("TickChain dropped a duplicate input that could not run within 50 ms");
        }
        if ((plan & DualInputScheduler.DUE_LEFT) != 0 && config.isLeftDuplicationActive()) {
            dispatch(minecraft, Channel.LEFT);
        }
        if ((plan & DualInputScheduler.DUE_RIGHT) != 0 && config.isRightDuplicationActive()) {
            dispatch(minecraft, Channel.RIGHT);
        }
    }

    private static boolean isQueued(KeyMapping mapping) {
        return mapping != null && ((KeyMappingAccessor) mapping).tickchain$getClickCount() > 0;
    }

    private void dispatch(Minecraft minecraft, Channel channel) {
        if (!playerUsable(minecraft)) {
            return;
        }
        dispatching = true;
        try {
            // If the player pressed a single hotbar number key during the delay, Minecraft has
            // queued the KeyMapping click but normally applies it only at the next 20 Hz tick.
            // Applying that one already-queued slot selection now keeps number-key switching as
            // responsive as scroll-wheel switching. All other keyboard handling is untouched.
            promoteSingleQueuedHotbarSelection(minecraft);
            MinecraftInvoker invoker = (MinecraftInvoker) (Object) minecraft;
            if (channel == Channel.LEFT) {
                invoker.tickchain$invokeStartAttack();
            } else {
                invoker.tickchain$invokeStartUseItem();
            }
            dispatchedCount++;
        } finally {
            dispatching = false;
        }
    }

    private void promoteSingleQueuedHotbarSelection(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null || player.isSpectator() || player.hasInfiniteMaterials()) {
            return;
        }
        KeyMapping[] slots = minecraft.options.keyHotbarSlots;
        int queuedSlot = -1;
        int totalClicks = 0;
        for (int i = 0; i < slots.length; i++) {
            int clicks = ((KeyMappingAccessor) slots[i]).tickchain$getClickCount();
            if (clicks > 0) {
                totalClicks += clicks;
                queuedSlot = i;
                if (totalClicks > 1) {
                    return;
                }
            }
        }
        if (totalClicks == 1 && queuedSlot >= 0) {
            ((KeyMappingAccessor) slots[queuedSlot]).tickchain$setClickCount(0);
            player.getInventory().setSelectedSlot(queuedSlot);
        }
    }

    // ---------------------------------------------------------------------
    // Lifecycle, cancellation and client tick
    // ---------------------------------------------------------------------

    private boolean checkLifecycle(Minecraft minecraft, long nowNanos, boolean forDispatch) {
        if (minecraft.level != trackedLevel || minecraft.player != trackedPlayer) {
            cancelTransient("world or player changed", nowNanos);
            activation.reset();
            trackedLevel = minecraft.level;
            trackedPlayer = minecraft.player;
            return forDispatch ? playerUsable(minecraft) : true;
        }
        if (minecraft.player == null || minecraft.level == null || minecraft.gameMode == null) {
            cancelTransient("no active world", nowNanos);
            activation.reset();
            return false;
        }
        if (minecraft.player.isDeadOrDying()) {
            cancelTransient("player died", nowNanos);
            activation.reset();
            return false;
        }
        if (!forDispatch) {
            return true;
        }
        return playerUsable(minecraft);
    }

    private void cancelTransient(String reason, long nowNanos) {
        boolean hadWork = scheduler.hasPending() || physicalLeftPending || physicalRightPending;
        scheduler.clear();
        physicalLeftPending = false;
        physicalRightPending = false;
        if (hadWork) {
            cancelledCount++;
            lastStopReason = reason;
        }
    }

    /** Called from Gui.setScreen whenever a non-null screen is about to open. */
    public void onScreenOpening(Screen screen) {
        if (screen != null) {
            cancelTransient("screen opened", System.nanoTime());
        }
    }

    /** Fabric END_CLIENT_TICK. Handles menu key, axe polling, cancellation and stale tokens. */
    public void onEndTick(Minecraft minecraft) {
        long nowNanos = System.nanoTime();
        checkLifecycle(minecraft, nowNanos, false);
        observeMainHand(minecraft, nowNanos);

        if (!playerUsable(minecraft)) {
            cancelTransient("input unavailable", nowNanos);
            physicalLeftPending = false;
            physicalRightPending = false;
            return;
        }

        while (openMenuKey != null && openMenuKey.consumeClick()) {
            if (minecraft.gui.screen() == null) {
                minecraft.gui.setScreen(new TickChainConfigScreen(this));
            }
            break;
        }

        // A press token that survived handleKeybinds did not correspond to an executed primary
        // input (for example the button was drained while using an item). Never let it linger.
        physicalLeftPending = false;
        physicalRightPending = false;
    }

    public void onClientStopping(Minecraft minecraft) {
        scheduler.clear();
        physicalLeftPending = false;
        physicalRightPending = false;
        saveConfig();
    }

    // ---------------------------------------------------------------------
    // HUD data and rendering (Fabric HudElement)
    // ---------------------------------------------------------------------

    public int lastDelayMs() {
        return lastDelayMs;
    }

    public Channel lastDelayChannel() {
        return lastDelayChannel;
    }

    public boolean hasRecentDelay(long nowNanos) {
        return lastDelayMs >= 0 && nowNanos - lastDelayAtNanos <= LAST_DELAY_DISPLAY_NANOS;
    }

    public String delaySummary() {
        return delaySummary;
    }

    public long acceptedCount() {
        return acceptedCount;
    }

    public long dispatchedCount() {
        return dispatchedCount;
    }

    public long expiredCount() {
        return expiredCount;
    }

    public long cancelledCount() {
        return cancelledCount;
    }

    public String lastStopReason() {
        return lastStopReason;
    }

    /** Renders the optional HUD; registered as a Fabric HUD element in TickChainClient. */
    public void renderHud(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!config.hudEnabled) {
            return;
        }
        if (minecraft.player == null || minecraft.level == null || minecraft.gui.hud.isHidden()) {
            return;
        }
        if (minecraft.gui.screen() != null || minecraft.gui.overlay() != null) {
            return;
        }
        long nowNanos = System.nanoTime();
        boolean armed = isArmed(nowNanos);

        int lineCount = 0;
        String[] lines = new String[3];
        if (config.hudShowActivation) {
            lines[lineCount++] = !config.enabled ? "TickChain: OFF" : (armed ? "TickChain: ARMED" : "TickChain: READY");
        }
        if (config.hudShowRemaining && armed) {
            lines[lineCount++] = "Active: " + formatSeconds(remainingActivationMs(nowNanos));
        }
        if (config.hudShowDelay) {
            if (hasRecentDelay(nowNanos)) {
                lines[lineCount++] = "Delay: " + lastDelayMs + " ms (" + (lastDelayChannel == Channel.LEFT ? "L" : "R") + ")";
            } else {
                lines[lineCount++] = "Delay: " + delaySummary;
            }
        }
        if (lineCount == 0) {
            return;
        }

        int maxWidth = 0;
        for (int i = 0; i < lineCount; i++) {
            maxWidth = Math.max(maxWidth, minecraft.font.width(lines[i]));
        }
        int boxWidth = maxWidth + 8;
        int boxHeight = lineCount * 10 + 5;
        int margin = 4;
        HudPosition position = config.hudPosition;
        int x = position == HudPosition.TOP_RIGHT || position == HudPosition.BOTTOM_RIGHT
                ? graphics.guiWidth() - margin - boxWidth
                : margin;
        int y = position == HudPosition.BOTTOM_LEFT || position == HudPosition.BOTTOM_RIGHT
                ? graphics.guiHeight() - margin - boxHeight
                : margin;

        graphics.fill(x, y, x + boxWidth, y + boxHeight, 0x70000000);
        graphics.fill(x, y, x + boxWidth, y + 1, 0x703F4650);
        graphics.fill(x, y + boxHeight - 1, x + boxWidth, y + boxHeight, 0x703F4650);
        int textX = x + 4;
        int textY = y + 3;
        for (int i = 0; i < lineCount; i++) {
            String line = lines[i];
            int color;
            if (i == 0 && line.startsWith("TickChain:")) {
                color = !config.enabled ? 0xFF9A9A9A : (armed ? 0xFF55FFFF : 0xFFE0E0E0);
            } else {
                color = armed ? 0xFFE8FFFF : 0xFFD0D0D0;
            }
            graphics.text(minecraft.font, line, textX, textY, color, true);
            textY += 10;
        }
    }

    private static String formatSeconds(long milliseconds) {
        long seconds = milliseconds / 1000L;
        long tenths = (milliseconds % 1000L + 50L) / 100L;
        if (tenths >= 10L) {
            seconds++;
            tenths = 0L;
        }
        return seconds + "." + tenths + " s";
    }
}
