package dev.tickchain.legacy;

import dev.tickchain.core.TickChainConfig;
import dev.tickchain.core.TickChainConfig.DelaySettings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

/**
 * Minecraft 1.8.9 TickChain configuration screen.
 *
 * <p>Built exclusively from native 1.8.9 GuiScreen/GuiButton widgets and vanilla button/slider
 * textures. Layout mirrors the modern Fabric screen: category navigation on the left, setting
 * rows on the right, a live help strip and a standard Done button. Every control writes the
 * shared config immediately and saves it; the screen also saves when closed.</p>
 */
public final class TickChainConfigScreen extends GuiScreen {
    private static final int ROW_HEIGHT = 20;
    private static final int MAX_DELAY = TickChainConfig.ABSOLUTE_MAX_DELAY_MS;
    private static final int AXE_STEP = 50;
    private static final int ACTIVATION_STEP = 50;

    private static final int COLOR_PANEL = 0xD0101216;
    private static final int COLOR_SIDEBAR = 0x60000000;
    private static final int COLOR_BORDER_OUTER = 0xFF000000;
    private static final int COLOR_BORDER_INNER = 0xFF555C66;
    private static final int COLOR_SEPARATOR = 0xFF383E47;
    private static final int COLOR_TEXT = 0xFFE8E8E8;
    private static final int COLOR_MUTED = 0xFFA7AFBA;
    private static final int COLOR_ACCENT = 0xFF55FFFF;

    private enum Category {
        GENERAL("General"),
        LEFT_CLICK("Left Click"),
        RIGHT_CLICK("Right Click"),
        INPUT_TIMING("Input Timing"),
        HUD("HUD"),
        ABOUT("About");

        final String label;

        Category(String label) {
            this.label = label;
        }
    }

    private static final class Row {
        final int x;
        final int y;
        final int width;
        final int height;
        final int controlWidth;
        final String label;
        final String description;

        Row(int x, int y, int width, int height, int controlWidth, String label, String description) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.controlWidth = controlWidth;
            this.label = label;
            this.description = description;
        }
    }

    private final TickChainRuntime runtime;
    private final List<Row> rows = new ArrayList<Row>();
    private final LegacySlider[][] timingPair = new LegacySlider[2][2];
    private Category selectedCategory = Category.GENERAL;
    private int nextButtonId;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int sidebarWidth;
    private int contentX;
    private int contentWidth;
    private int contentTop;
    private int controlWidth;
    private int helpY;
    private int helpHeight;
    private int footerLineY;
    private int footerY;
    private int doneWidth;
    private int tabX;
    private int tabY;
    private int tabWidth;
    private int tabPitch;
    private int rowPitch;

    public TickChainConfigScreen(TickChainRuntime runtime) {
        this(runtime, Category.GENERAL);
    }

    private TickChainConfigScreen(TickChainRuntime runtime, Category category) {
        this.runtime = runtime;
        this.selectedCategory = category;
    }

    private TickChainConfig config() {
        return runtime.config();
    }

    private void computeLayout() {
        panelWidth = Math.min(464, Math.max(296, width - 8));
        panelHeight = Math.min(264, Math.max(220, height - 8));
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        sidebarWidth = Math.min(108, Math.max(82, Math.round(panelWidth * 0.24F)));
        contentX = panelX + sidebarWidth + 12;
        contentWidth = panelX + panelWidth - 8 - contentX;
        controlWidth = TickChainConfig.clamp((int) (contentWidth * 0.43F), 84, 132);
        if (controlWidth > contentWidth - 80) {
            controlWidth = Math.max(60, contentWidth - 80);
        }

        int headerHeight = 23;
        int footerHeight = 27;
        helpHeight = 24;
        contentTop = panelY + headerHeight + 6;
        footerLineY = panelY + panelHeight - footerHeight;
        helpY = footerLineY - helpHeight;
        footerY = footerLineY + 4;
        doneWidth = Math.min(96, Math.max(76, panelWidth / 5));
        int available = helpY - contentTop;
        rowPitch = TickChainConfig.clamp(available / 7, ROW_HEIGHT, 23);

        tabX = panelX + 6;
        tabY = panelY + headerHeight + 6;
        tabWidth = sidebarWidth - 12;
        tabPitch = 22;
    }

    @Override
    public void initGui() {
        computeLayout();
        rows.clear();
        nextButtonId = 0;
        timingPair[0][0] = null;
        timingPair[0][1] = null;
        timingPair[1][0] = null;
        timingPair[1][1] = null;

        addSidebar();
        addDoneButton();
        switch (selectedCategory) {
            case GENERAL:
                buildGeneral();
                break;
            case LEFT_CLICK:
                buildDelayPage(config().left, false);
                break;
            case RIGHT_CLICK:
                buildDelayPage(config().right, true);
                break;
            case INPUT_TIMING:
                buildInputTiming();
                break;
            case HUD:
                buildHud();
                break;
            case ABOUT:
                // Read-only page; text is drawn in drawScreen.
                break;
            default:
                break;
        }
    }


    private void addSidebar() {
        final Category[] categories = Category.values();
        for (int i = 0; i < categories.length; i++) {
            final Category category = categories[i];
            LegacyTabButton tab = new LegacyTabButton(nextButtonId++, tabX, tabY + i * tabPitch,
                    tabWidth, ROW_HEIGHT, selectedCategory == category,
                    () -> category.label,
                    button -> selectCategory(category));
            buttonList.add(tab);
        }
    }

    private void addDoneButton() {
        LegacyActionButton done = new LegacyActionButton(nextButtonId++,
                panelX + panelWidth - 8 - doneWidth, footerY, doneWidth, ROW_HEIGHT,
                () -> "Done", button -> closeScreen());
        buttonList.add(done);
    }

    private void selectCategory(Category category) {
        if (category != selectedCategory && mc != null) {
            mc.displayGuiScreen(new TickChainConfigScreen(runtime, category));
        }
    }

    private void closeScreen() {
        save();
        if (mc != null) {
            mc.displayGuiScreen((GuiScreen) null);
        }
    }

    @Override
    public void onGuiClosed() {
        save();
    }

    // ---------------------------------------------------------------------
    // Page builders
    // ---------------------------------------------------------------------

    private int rowY(int index) {
        return contentTop + index * rowPitch;
    }

    private Row addRow(int index, String label, String description) {
        Row row = new Row(contentX, rowY(index), contentWidth, ROW_HEIGHT, controlWidth, label, description);
        rows.add(row);
        return row;
    }

    private int controlX() {
        return contentX + contentWidth - controlWidth;
    }

    private void addToggle(int index, String label, String description,
                           final BooleanSupplier getter, final Runnable action) {
        addRow(index, label, description);
        LegacyActionButton button = new LegacyActionButton(nextButtonId++,
                controlX(), rowY(index), controlWidth, ROW_HEIGHT,
                () -> onOff(getter.getAsBoolean()),
                pressed -> {
                    action.run();
                    save();
                });
        buttonList.add(button);
    }

    private void addSlider(int index, String label, String description, int min, int max, int step,
                           int initial, final IntConsumer onChange) {
        addRow(index, label, description);
        LegacySlider slider = new LegacySlider(nextButtonId++, controlX(), rowY(index), controlWidth,
                min, max, step, initial, value -> {
                    onChange.accept(value);
                });
        buttonList.add(slider);
    }

    private void addModeButton(int index, String label, String description, final DelaySettings delay) {
        addRow(index, label, description);
        LegacyActionButton button = new LegacyActionButton(nextButtonId++,
                controlX(), rowY(index), controlWidth, ROW_HEIGHT,
                () -> delay.modeLabel(),
                pressed -> {
                    if (delay.usesRandomDelay()) {
                        delay.randomized = false;
                        delay.fixedMode = false;
                    } else {
                        delay.randomized = true;
                        delay.fixedMode = false;
                    }
                    save();
                });
        buttonList.add(button);
    }

    private static String onOff(boolean value) {
        return value ? "ON" : "OFF";
    }

    private void buildGeneral() {
        addToggle(0, "Master switch", "Master switch for arming and every duplicated input.",
                () -> config().enabled, () -> config().enabled = !config().enabled);
        addToggle(1, "Left click", "Duplicate a physical left click while armed.",
                () -> config().leftEnabled, () -> config().leftEnabled = !config().leftEnabled);
        addToggle(2, "Right click", "Duplicate a physical right click while armed.",
                () -> config().rightEnabled, () -> config().rightEnabled = !config().rightEnabled);
        addSlider(3, "Axe history", "How recently an axe counts as held; refreshes while held.",
                TickChainConfig.AXE_HISTORY_MIN_MS, TickChainConfig.AXE_HISTORY_MAX_MS, AXE_STEP,
                config().axeHistoryMs, value -> {
                    config().axeHistoryMs = value;
                    save();
                });
        addSlider(4, "Activation", "How long an axe sighting keeps TickChain armed.",
                TickChainConfig.ACTIVATION_MIN_MS, TickChainConfig.ACTIVATION_MAX_MS, ACTIVATION_STEP,
                config().activationMs, value -> {
                    config().activationMs = value;
                    save();
                });
    }

    private void buildDelayPage(final DelaySettings delay, final boolean right) {
        String side = right ? "right" : "left";
        addToggle(0, right ? "Enable right click" : "Enable left click",
                "Allow " + side + " clicks to schedule a second independent input.",
                right ? () -> config().rightEnabled : () -> config().leftEnabled,
                () -> {
                    if (right) {
                        config().rightEnabled = !config().rightEnabled;
                    } else {
                        config().leftEnabled = !config().leftEnabled;
                    }
                });
        addToggle(1, "Random delay", "Draw a fresh random delay for every " + side + " click.",
                () -> delay.randomized, () -> {
                    delay.randomized = !delay.randomized;
                    if (delay.randomized) {
                        delay.fixedMode = false;
                    }
                });
        final LegacySlider[] pair = new LegacySlider[2];
        pair[0] = addPairedSlider(2, "Minimum delay", "Shortest randomized delay for " + side + " clicks.",
                delay.minDelayMs, value -> {
                    delay.minDelayMs = value;
                    if (delay.maxDelayMs < value) {
                        delay.maxDelayMs = value;
                        if (pair[1] != null) {
                            pair[1].setDisplayedValue(value);
                        }
                    }
                    save();
                });
        pair[1] = addPairedSlider(3, "Maximum delay", "Longest randomized delay; hard-capped at 50 ms.",
                delay.maxDelayMs, value -> {
                    delay.maxDelayMs = value;
                    if (delay.minDelayMs > value) {
                        delay.minDelayMs = value;
                        if (pair[0] != null) {
                            pair[0].setDisplayedValue(value);
                        }
                    }
                    save();
                });
        addToggle(4, "Fixed mode", "Ignore random timing and always use the fixed delay.",
                () -> delay.fixedMode, () -> delay.fixedMode = !delay.fixedMode);
        addSlider(5, "Fixed delay", "Delay used in fixed mode or when random is off.",
                0, MAX_DELAY, 1, delay.fixedDelayMs, value -> {
                    delay.fixedDelayMs = value;
                    save();
                });
    }

    private LegacySlider addPairedSlider(int index, String label, String description, int initial,
                                         final IntConsumer onChange) {
        addRow(index, label, description);
        LegacySlider slider = new LegacySlider(nextButtonId++, controlX(), rowY(index), controlWidth,
                0, MAX_DELAY, 1, initial, value -> onChange.accept(value));
        buttonList.add(slider);
        return slider;
    }

    private void buildInputTiming() {
        addModeButton(0, "Left timing", "Choose random timing or the fixed delay for left clicks.", config().left);
        timingPair[0][0] = addPairedSlider(1, "Left minimum", "Shortest randomized left-click delay (0-50 ms).",
                config().left.minDelayMs, value -> updateMin(config().left, true, value));
        timingPair[0][1] = addPairedSlider(2, "Left maximum", "Longest randomized left-click delay; max 50 ms.",
                config().left.maxDelayMs, value -> updateMax(config().left, true, value));
        addModeButton(3, "Right timing", "Choose random timing or the fixed delay for right clicks.", config().right);
        timingPair[1][0] = addPairedSlider(4, "Right minimum", "Shortest randomized right-click delay (0-50 ms).",
                config().right.minDelayMs, value -> updateMin(config().right, false, value));
        timingPair[1][1] = addPairedSlider(5, "Right maximum", "Longest randomized right-click delay; max 50 ms.",
                config().right.maxDelayMs, value -> updateMax(config().right, false, value));
    }

    private void updateMin(DelaySettings delay, boolean left, int value) {
        delay.minDelayMs = value;
        if (delay.maxDelayMs < value) {
            delay.maxDelayMs = value;
            LegacySlider max = timingPair[left ? 0 : 1][1];
            if (max != null) {
                max.setDisplayedValue(value);
            }
        }
        save();
    }

    private void updateMax(DelaySettings delay, boolean left, int value) {
        delay.maxDelayMs = value;
        if (delay.minDelayMs > value) {
            delay.minDelayMs = value;
            LegacySlider min = timingPair[left ? 0 : 1][0];
            if (min != null) {
                min.setDisplayedValue(value);
            }
        }
        save();
    }

    private void buildHud() {
        addToggle(0, "HUD indicator", "Show the small TickChain status indicator in game.",
                () -> config().hudEnabled, () -> config().hudEnabled = !config().hudEnabled);
        addToggle(1, "Activation status", "First HUD line: ARMED, READY or OFF.",
                () -> config().hudShowActivation, () -> config().hudShowActivation = !config().hudShowActivation);
        addToggle(2, "Remaining time", "Show time left before arming expires.",
                () -> config().hudShowRemaining, () -> config().hudShowRemaining = !config().hudShowRemaining);
        addToggle(3, "Delay display", "Show the last generated delay, or the current range.",
                () -> config().hudShowDelay, () -> config().hudShowDelay = !config().hudShowDelay);
        addRow(4, "Position", "Cycle the HUD anchor position.");
        LegacyActionButton position = new LegacyActionButton(nextButtonId++,
                controlX(), rowY(4), controlWidth, ROW_HEIGHT,
                () -> config().hudPosition.displayName(),
                pressed -> {
                    config().hudPosition = config().hudPosition.next();
                    save();
                });
        buttonList.add(position);
    }

    private void save() {
        runtime.saveConfig();
    }

    // ---------------------------------------------------------------------
    // Rendering (native 1.8.9 GuiButton widgets plus vanilla fill/text calls)
    // ---------------------------------------------------------------------

    private void drawPanel() {
        // Panel shadow and dark translucent body.
        Gui.drawRect(panelX + 3, panelY + 3, panelX + panelWidth + 3, panelY + panelHeight + 3, 0x60000000);
        Gui.drawRect(panelX, panelY, panelX + panelWidth, panelY + panelHeight, COLOR_PANEL);
        outline(panelX, panelY, panelWidth, panelHeight, COLOR_BORDER_OUTER);
        outline(panelX + 1, panelY + 1, panelWidth - 2, panelHeight - 2, COLOR_BORDER_INNER);

        int headerLine = panelY + 22;
        Gui.drawRect(panelX + 2, panelY + 2, panelX + sidebarWidth, panelY + panelHeight - 2, COLOR_SIDEBAR);
        Gui.drawRect(panelX + 3, headerLine, panelX + panelWidth - 3, headerLine + 1, COLOR_SEPARATOR);
        Gui.drawRect(panelX + sidebarWidth + 2, panelY + 27, panelX + sidebarWidth + 3, panelY + panelHeight - 7, COLOR_SEPARATOR);
        Gui.drawRect(panelX + 6, footerLineY, panelX + panelWidth - 6, footerLineY + 1, COLOR_SEPARATOR);

        if (selectedCategory != Category.ABOUT) {
            Gui.drawRect(contentX - 4, helpY, panelX + panelWidth - 6, helpY + helpHeight, 0x40000000);
        }
    }

    private static void outline(int x, int y, int width, int height, int color) {
        Gui.drawRect(x, y, x + width, y + 1, color);
        Gui.drawRect(x, y + height - 1, x + width, y + height, color);
        Gui.drawRect(x, y + 1, x + 1, y + height - 1, color);
        Gui.drawRect(x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        drawPanel();
        super.drawScreen(mouseX, mouseY, partialTicks);

        // Header labels.
        this.fontRendererObj.drawStringWithShadow("TickChain", panelX + 9, panelY + 8, COLOR_ACCENT & 0xFFFFFF);
        this.fontRendererObj.drawStringWithShadow(selectedCategory.label, contentX, panelY + 8, COLOR_TEXT & 0xFFFFFF);
        String corner = "v1.0.0";
        this.fontRendererObj.drawStringWithShadow(corner,
                panelX + panelWidth - 9 - this.fontRendererObj.getStringWidth(corner), panelY + 8,
                COLOR_MUTED & 0xFFFFFF);

        // Selected tab accent bar, drawn over the native highlighted tab button.
        int selectedIndex = selectedCategory.ordinal();
        int accentY = tabY + selectedIndex * tabPitch;
        Gui.drawRect(tabX + 1, accentY + 2, tabX + 3, accentY + ROW_HEIGHT - 2, COLOR_ACCENT);

        // Setting labels and hovered-row detection.
        Row hovered = null;
        for (Row row : rows) {
            int labelWidth = row.width - row.controlWidth - 6;
            String label = this.fontRendererObj.trimStringToWidth(row.label, Math.max(10, labelWidth));
            this.fontRendererObj.drawStringWithShadow(label, row.x, row.y + 6, COLOR_TEXT & 0xFFFFFF);
            if (mouseX >= row.x && mouseX < row.x + row.width && mouseY >= row.y && mouseY < row.y + row.height) {
                hovered = row;
            }
        }

        if (selectedCategory == Category.ABOUT) {
            drawAbout();
            return;
        }

        String help = hovered != null ? hovered.description : defaultSummary();
        int helpColor = hovered != null ? COLOR_TEXT : COLOR_MUTED;
        List<String> lines = this.fontRendererObj.listFormattedStringToWidth(help, contentWidth);
        for (int i = 0; i < lines.size(); i++) {
            if (i * 10 + 9 > helpHeight - 3) {
                break;
            }
            this.fontRendererObj.drawStringWithShadow(lines.get(i), contentX, helpY + 3 + i * 10, helpColor & 0xFFFFFF);
        }
    }

    private String defaultSummary() {
        switch (selectedCategory) {
            case GENERAL:
                return "Axe history " + config().axeHistoryMs + " ms | Activation " + config().activationMs + " ms";
            case LEFT_CLICK:
                return "Left click: " + config().left.summary() + " (" + config().left.modeLabel().toLowerCase() + ")";
            case RIGHT_CLICK:
                return "Right click: " + config().right.summary() + " (" + config().right.modeLabel().toLowerCase() + ")";
            case INPUT_TIMING:
                return "L " + config().left.summary() + " " + config().left.modeLabel().toLowerCase()
                        + " | R " + config().right.summary() + " " + config().right.modeLabel().toLowerCase()
                        + " | " + MAX_DELAY + " ms limit";
            case HUD:
                return "HUD " + (config().hudEnabled ? "on" : "off") + " | " + config().hudPosition.displayName();
            case ABOUT:
                return "Settings save automatically.";
            default:
                return "";
        }
    }

    private void drawAbout() {
        String[] paragraphs = {
                "TickChain v1.0.0 - client-side PvP input utility.",
                "Hold an axe to arm. One physical click schedules a second input after a short delay. "
                        + "The second input uses your live hotbar slot and held item.",
                "Left and right clicks have separate timing. Random delays reset every click "
                        + "(18-35 ms by default) and never exceed 50 ms. Late inputs are cancelled.",
                "Menu key: Right Shift (change it in Controls > TickChain). Settings save automatically.",
                "Server-side validity, tick boundaries and network latency still apply."
        };
        int y = contentTop;
        int limit = footerLineY - 3;
        for (String paragraph : paragraphs) {
            List<String> lines = this.fontRendererObj.listFormattedStringToWidth(paragraph, contentWidth);
            for (String line : lines) {
                if (y + 9 > limit) {
                    return;
                }
                this.fontRendererObj.drawStringWithShadow(line, contentX, y, COLOR_TEXT & 0xFFFFFF);
                y += 10;
            }
            y += 4;
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button instanceof LegacyActionButton) {
            ((LegacyActionButton) button).activate();
        }
    }
}
