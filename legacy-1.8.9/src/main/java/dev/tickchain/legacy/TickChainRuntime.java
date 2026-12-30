package dev.tickchain.legacy;

import dev.tickchain.core.ActivationTracker;
import dev.tickchain.core.ConfigStore;
import dev.tickchain.core.DelayGenerator;
import dev.tickchain.core.DualInputScheduler;
import dev.tickchain.core.DualInputScheduler.Channel;
import dev.tickchain.core.HudPosition;
import dev.tickchain.core.TickChainConfig;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Minecraft 1.8.9 Forge runtime adapter for TickChain.
 *
 * <p>The pure timing logic is shared with the modern Fabric builds. On 1.8.9 there is no mixin
 * layer in this Forge generation, so physical presses are observed from Forge's
 * {@link InputEvent.MouseInputEvent}, the completed vanilla primary input is acknowledged at
 * the end of the client tick, and due second inputs are dispatched from the per-frame
 * {@link TickEvent.RenderTickEvent} on the client thread. No background thread, sleep, OS mouse
 * automation or pre-captured item reference is used.</p>
 *
 * <p>The second input calls Minecraft's own private {@code clickMouse()} /
 * {@code rightClickMouse()} routines via Forge's deobfuscation-aware reflection helper. Those
 * routines perform a fresh ray trace and read the player's live hotbar slot and current item at
 * execution time. Forge's helper resolves both MCP (development) and SRG (production) names.</p>
 */
public final class TickChainRuntime {
    public static final String MOD_ID = "tickchain";
    public static final Logger LOGGER = LogManager.getLogger("TickChain");
    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final long LAST_DELAY_DISPLAY_NANOS = 3_000L * NANOS_PER_MILLI;
    private static final int MOUSE_BUTTON_LEFT = 0;
    private static final int MOUSE_BUTTON_RIGHT = 1;
    /** 1.8.9 KeyBinding codes for the two physical mouse buttons. */
    private static final int KEY_CODE_LEFT_MOUSE = -100;
    private static final int KEY_CODE_RIGHT_MOUSE = -99;

    private static volatile TickChainRuntime instance;
    private static Method clickMouseMethod;
    private static Method rightClickMouseMethod;
    private static Field leftClickCounterField;

    private final TickChainConfig config;
    private final ConfigStore store;
    private final ActivationTracker activation = new ActivationTracker();
    private final DualInputScheduler scheduler = new DualInputScheduler();
    private final DelayGenerator delayGenerator = new DelayGenerator();

    private KeyBinding openMenuKey;
    private WorldClient trackedWorld;
    private EntityPlayerSP trackedPlayer;

    private boolean physicalLeftPending;
    private boolean physicalRightPending;
    private boolean dispatching;
    private long clientTickSequence;
    private long physicalLeftTick = -1L;
    private long physicalRightTick = -1L;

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

    /** Creates, loads and publishes the singleton runtime during mod pre-initialization. */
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

    /** Registers the rebindable Right Shift menu key in vanilla Controls. */
    public void registerKeyBinding() {
        openMenuKey = new KeyBinding("key.tickchain.open_menu", Keyboard.KEY_RSHIFT, "key.categories.tickchain");
        ClientRegistry.registerKeyBinding(openMenuKey);
    }

    public KeyBinding openMenuKey() {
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
        if (stack == null) {
            return false;
        }
        Item item = stack.getItem();
        if (item == null) {
            return false;
        }
        if (item instanceof ItemAxe) {
            return true;
        }
        if (item.getToolClasses(stack).contains("axe")) {
            return true;
        }
        String name = item.getRegistryName();
        return name != null && (name.endsWith(":axe") || name.endsWith("_axe"));
    }

    private void observeMainHand(Minecraft minecraft, long nowNanos) {
        EntityPlayerSP player = minecraft.thePlayer;
        if (!config.enabled || player == null || minecraft.theWorld == null || isPlayerDead(player)) {
            activation.reset();
            return;
        }
        activation.update(isAxe(player.inventory.getCurrentItem()), nowNanos, config.axeHistoryMs, config.activationMs);
    }

    public boolean isArmed(long nowNanos) {
        return config.enabled && activation.isArmed(nowNanos);
    }

    public long remainingActivationMs(long nowNanos) {
        return isArmed(nowNanos) ? activation.remainingMillis(nowNanos) : 0L;
    }

    // ---------------------------------------------------------------------
    // Physical press capture (Forge InputEvent.MouseInputEvent)
    // ---------------------------------------------------------------------

    @SubscribeEvent
    public void onMouseInput(InputEvent.MouseInputEvent event) {
        if (!Mouse.getEventButtonState()) {
            return;
        }
        int button = Mouse.getEventButton();
        if (button != MOUSE_BUTTON_LEFT && button != MOUSE_BUTTON_RIGHT) {
            return;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft != null) {
            onPhysicalPress(minecraft, button);
        }
    }

    /**
     * Called after vanilla has processed the physical press into a KeyBinding click. The token
     * only schedules at the end of this client tick if the matching vanilla primary input was
     * actually eligible to execute. The synthetic second input never passes through this path.
     */
    private void onPhysicalPress(Minecraft minecraft, int mouseButton) {
        long nowNanos = System.nanoTime();
        checkLifecycle(minecraft, nowNanos, false);
        observeMainHand(minecraft, nowNanos);
        boolean armed = isArmed(nowNanos);
        if (!armed || !canUseGameInput(minecraft) || minecraft.thePlayer == null) {
            return;
        }
        EntityPlayerSP player = minecraft.thePlayer;
        if (player.isUsingItem() || isPlayerDead(player)) {
            return;
        }
        if (mouseButton == MOUSE_BUTTON_LEFT) {
            if (minecraft.gameSettings.keyBindAttack.getKeyCode() != KEY_CODE_LEFT_MOUSE) {
                return;
            }
            if (readLeftClickCounter(minecraft) > 1) {
                // The counter is decremented once after the mouse loop and before clickMouse().
                // Values above one still suppress this tick's primary attack.
                return;
            }
            physicalLeftPending = config.leftEnabled;
            physicalLeftTick = clientTickSequence;
        } else if (mouseButton == MOUSE_BUTTON_RIGHT) {
            if (minecraft.gameSettings.keyBindUseItem.getKeyCode() != KEY_CODE_RIGHT_MOUSE) {
                return;
            }
            if (minecraft.playerController.getIsHittingBlock()) {
                // rightClickMouse() is a no-op while a block is being mined.
                return;
            }
            physicalRightPending = config.rightEnabled;
            physicalRightTick = clientTickSequence;
        }
    }

    // ---------------------------------------------------------------------
    // Primary acknowledgement and duplicate scheduling
    // ---------------------------------------------------------------------

    private void scheduleDuplicate(Minecraft minecraft, Channel channel, long nowNanos) {
        if (dispatching || !canUseGameInput(minecraft) || minecraft.thePlayer == null) {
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
    // Delayed second input dispatch (RenderTickEvent.START, once per frame)
    // ---------------------------------------------------------------------

    private static boolean canUseGameInput(Minecraft minecraft) {
        return minecraft.thePlayer != null
                && minecraft.theWorld != null
                && minecraft.playerController != null
                && minecraft.currentScreen == null
                && minecraft.inGameHasFocus
                && Display.isCreated()
                && Display.isActive();
    }

    private boolean playerUsable(Minecraft minecraft) {
        return canUseGameInput(minecraft)
                && !isPlayerDead(minecraft.thePlayer)
                && !minecraft.thePlayer.isSpectator();
    }

    private static boolean isPlayerDead(EntityPlayerSP player) {
        return player == null || player.isDead || player.getHealth() <= 0.0F;
    }

    /** Called from RenderTickEvent.START for every rendered frame. */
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

    private void dispatch(Minecraft minecraft, Channel channel) {
        if (!playerUsable(minecraft) || minecraft.thePlayer.isUsingItem()) {
            // Vanilla drains attack/use clicks while an item is in use; never bypass that rule.
            return;
        }
        dispatching = true;
        try {
            // clickMouse()/rightClickMouse() perform a fresh ray trace and read the live
            // inventory.currentItem / ItemStack at this exact moment. No item is cached.
            if (channel == Channel.LEFT) {
                invokeClickMouse(minecraft);
            } else {
                invokeRightClickMouse(minecraft);
            }
            dispatchedCount++;
        } catch (Exception error) {
            LOGGER.error("TickChain could not invoke the vanilla {} input routine", channel == Channel.LEFT ? "left" : "right", error);
        } finally {
            dispatching = false;
        }
    }

    private static Method clickMouseMethod() throws NoSuchMethodException {
        if (clickMouseMethod == null) {
            clickMouseMethod = ReflectionHelper.findMethod(Minecraft.class, (Minecraft) null,
                    new String[] {"clickMouse", "func_147116_af"});
        }
        return clickMouseMethod;
    }

    private static Method rightClickMouseMethod() throws NoSuchMethodException {
        if (rightClickMouseMethod == null) {
            rightClickMouseMethod = ReflectionHelper.findMethod(Minecraft.class, (Minecraft) null,
                    new String[] {"rightClickMouse", "func_147121_ag"});
        }
        return rightClickMouseMethod;
    }

    private static Field leftClickCounterField() throws NoSuchFieldException {
        if (leftClickCounterField == null) {
            Field field = ReflectionHelper.findField(Minecraft.class,
                    "leftClickCounter", "field_71429_W");
            field.setAccessible(true);
            leftClickCounterField = field;
        }
        return leftClickCounterField;
    }

    private static int readLeftClickCounter(Minecraft minecraft) {
        try {
            return leftClickCounterField().getInt(minecraft);
        } catch (Exception error) {
            LOGGER.error("TickChain could not read Minecraft.leftClickCounter", error);
            // Fail closed: without the counter a press token could fire after a suppressed click.
            return Integer.MAX_VALUE;
        }
    }

    private static void invokeClickMouse(Minecraft minecraft) throws InvocationTargetException, IllegalAccessException, NoSuchMethodException {
        clickMouseMethod().invoke(minecraft);
    }

    private static void invokeRightClickMouse(Minecraft minecraft) throws InvocationTargetException, IllegalAccessException, NoSuchMethodException {
        rightClickMouseMethod().invoke(minecraft);
    }

    // ---------------------------------------------------------------------
    // Lifecycle, cancellation and client tick
    // ---------------------------------------------------------------------

    private boolean checkLifecycle(Minecraft minecraft, long nowNanos, boolean forDispatch) {
        if (minecraft.theWorld != trackedWorld || minecraft.thePlayer != trackedPlayer) {
            cancelTransient("world or player changed", nowNanos);
            activation.reset();
            trackedWorld = minecraft.theWorld;
            trackedPlayer = minecraft.thePlayer;
            return forDispatch ? playerUsable(minecraft) : true;
        }
        if (minecraft.thePlayer == null || minecraft.theWorld == null || minecraft.playerController == null) {
            cancelTransient("no active world", nowNanos);
            activation.reset();
            return false;
        }
        if (isPlayerDead(minecraft.thePlayer)) {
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

    /** A non-null screen opening cancels pending inputs before the screen receives a click. */
    @SubscribeEvent
    public void onScreenOpening(GuiOpenEvent event) {
        if (event.gui != null) {
            cancelTransient("screen opened", System.nanoTime());
        }
    }

    /** ClientTickEvent.END: menu key, axe polling, primary acknowledgement and cancellation. */
    @SubscribeEvent
    public void onClientTickEnd(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft == null) {
            return;
        }
        long nowNanos = System.nanoTime();
        checkLifecycle(minecraft, nowNanos, false);
        observeMainHand(minecraft, nowNanos);

        if (!playerUsable(minecraft)) {
            cancelTransient("input unavailable", nowNanos);
            return;
        }

        while (openMenuKey != null && openMenuKey.isPressed()) {
            if (minecraft.currentScreen == null) {
                minecraft.displayGuiScreen(new TickChainConfigScreen(this));
            }
            break;
        }

        // Vanilla processed mouse and keyboard input earlier in this runTick. A surviving token
        // means the primary click/use routine was called (suppressed cases were filtered at
        // press time, and a GUI opened during this tick has already cancelled all tokens).
        boolean leftToken = physicalLeftPending;
        boolean rightToken = physicalRightPending;
        physicalLeftPending = false;
        physicalRightPending = false;
        if (leftToken && physicalLeftTick == clientTickSequence && minecraft.currentScreen == null) {
            scheduleDuplicate(minecraft, Channel.LEFT, System.nanoTime());
        }
        if (rightToken && physicalRightTick == clientTickSequence && minecraft.currentScreen == null) {
            scheduleDuplicate(minecraft, Channel.RIGHT, System.nanoTime());
        }
        physicalLeftTick = -1L;
        physicalRightTick = -1L;
        clientTickSequence++;
    }

    /** RenderTickEvent.START runs once per frame on the client thread, before rendering. */
    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft != null) {
            dispatchDue(minecraft);
        }
    }

    // ---------------------------------------------------------------------
    // HUD data and rendering (RenderGameOverlayEvent.Post, ElementType.ALL)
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

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }
        renderHud(event.resolution);
    }

    /** Renders the optional HUD in scaled GUI coordinates using only vanilla fill/text calls. */
    public void renderHud(ScaledResolution resolution) {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (!config.hudEnabled || minecraft == null || minecraft.thePlayer == null || minecraft.theWorld == null) {
            return;
        }
        if (minecraft.currentScreen != null || minecraft.gameSettings.hideGUI || resolution == null) {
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
            maxWidth = Math.max(maxWidth, minecraft.fontRendererObj.getStringWidth(lines[i]));
        }
        int boxWidth = maxWidth + 8;
        int boxHeight = lineCount * 10 + 5;
        int margin = 4;
        HudPosition position = config.hudPosition;
        int x = position == HudPosition.TOP_RIGHT || position == HudPosition.BOTTOM_RIGHT
                ? resolution.getScaledWidth() - margin - boxWidth
                : margin;
        int y = position == HudPosition.BOTTOM_LEFT || position == HudPosition.BOTTOM_RIGHT
                ? resolution.getScaledHeight() - margin - boxHeight
                : margin;

        Gui.drawRect(x, y, x + boxWidth, y + boxHeight, 0x70000000);
        Gui.drawRect(x, y, x + boxWidth, y + 1, 0x703F4650);
        Gui.drawRect(x, y + boxHeight - 1, x + boxWidth, y + boxHeight, 0x703F4650);
        int textX = x + 4;
        int textY = y + 3;
        for (int i = 0; i < lineCount; i++) {
            String line = lines[i];
            int color;
            if (i == 0 && line.startsWith("TickChain:")) {
                color = !config.enabled ? 0x9A9A9A : (armed ? 0x55FFFF : 0xE0E0E0);
            } else {
                color = armed ? 0xE8FFFF : 0xD0D0D0;
            }
            minecraft.fontRendererObj.drawStringWithShadow(line, (float) textX, (float) textY, color);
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
