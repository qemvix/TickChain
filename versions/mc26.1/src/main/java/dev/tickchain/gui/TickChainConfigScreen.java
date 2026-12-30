package dev.tickchain.gui;

import dev.tickchain.TickChainRuntime;
import dev.tickchain.core.HudPosition;
import dev.tickchain.core.TickChainConfig;
import dev.tickchain.core.TickChainConfig.DelaySettings;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Minecraft 26.3 TickChain configuration screen.
 *
 * <p>Uses only vanilla widgets (Button, AbstractSliderButton) and vanilla-style fills/text.
 * Layout: category navigation on the left, setting rows on the right, a live help strip and a
 * standard Done button. Every control writes the shared config immediately and saves it.</p>
 */
public final class TickChainConfigScreen extends Screen {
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

        private final String label;

        Category(String label) {
            this.label = label;
        }
    }

    private static final class Row {
        final int x;
        final int y;
        final int width;
        final int height;
        final String label;
        final String description;

        Row(int x, int y, int width, int height, String label, String description) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.label = label;
            this.description = description;
        }
    }

    private final TickChainRuntime runtime;
    private final List<Row> rows = new ArrayList<>();
    private Category selectedCategory = Category.GENERAL;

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
        super(Component.literal("TickChain Settings"));
        this.runtime = runtime;
    }

    private TickChainConfig config() {
        return runtime.config();
    }

    private void computeLayout() {
        panelWidth = Math.min(464, Math.max(296, width - 8));
        panelHeight = Math.min(264, Math.max(220, height - 8));
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        sidebarWidth = Math.min(108, Math.max(82, Math.round(panelWidth * 0.24f)));
        contentX = panelX + sidebarWidth + 12;
        contentWidth = panelX + panelWidth - 8 - contentX;
        controlWidth = TickChainConfig.clamp((int) (contentWidth * 0.43f), 84, 132);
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
    protected void init() {
        computeLayout();
        rows.clear();
        timingPair[0][0] = null;
        timingPair[0][1] = null;
        timingPair[1][0] = null;
        timingPair[1][1] = null;

        addSidebar();
        addDoneButton();
        switch (selectedCategory) {
            case GENERAL -> buildGeneral();
            case LEFT_CLICK -> buildDelayPage(config().left, false);
            case RIGHT_CLICK -> buildDelayPage(config().right, true);
            case INPUT_TIMING -> buildInputTiming();
            case HUD -> buildHud();
            case ABOUT -> {
                // Read-only page; text is drawn in extractRenderState.
            }
        }
    }

    private void addSidebar() {
        Category[] categories = Category.values();
        for (int i = 0; i < categories.length; i++) {
            Category category = categories[i];
            Button tab = Button.builder(Component.literal(category.label), button -> selectCategory(category))
                    .bounds(tabX, tabY + i * tabPitch, tabWidth, ROW_HEIGHT)
                    .build();
            tab.setOverrideRenderHighlightedSprite(() -> selectedCategory == category);
            addRenderableWidget(tab);
        }
    }

    private void addDoneButton() {
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
                .bounds(panelX + panelWidth - 8 - doneWidth, footerY, doneWidth, ROW_HEIGHT)
                .build());
    }

    private void selectCategory(Category category) {
        if (category != selectedCategory) {
            selectedCategory = category;
            rebuildWidgets();
        }
    }

    // ---------------------------------------------------------------------
    // Page builders
    // ---------------------------------------------------------------------

    private int rowY(int index) {
        return contentTop + index * rowPitch;
    }

    private Row addRow(int index, String label, String description) {
        Row row = new Row(contentX, rowY(index), contentWidth, ROW_HEIGHT, label, description);
        rows.add(row);
        return row;
    }

    private int controlX() {
        return contentX + contentWidth - controlWidth;
    }

    private void addToggle(int index, String label, String description, BooleanSupplier getter, Runnable action) {
        addRow(index, label, description);
        Button button = addRenderableWidget(Button.builder(onOff(getter.getAsBoolean()), pressed -> {
            action.run();
            save();
            pressed.setMessage(onOff(getter.getAsBoolean()));
        }).bounds(controlX(), rowY(index), controlWidth, ROW_HEIGHT).build());
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(description)));
    }

    private void addSlider(int index, String label, String description, int min, int max, int step, int initial,
                           IntConsumer onChange) {
        addRow(index, label, description);
        ConfigSlider slider = new ConfigSlider(controlX(), rowY(index), controlWidth, min, max, step, initial, onChange);
        addRenderableWidget(slider);
        slider.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(description)));
    }

    private void addModeButton(int index, String label, String description, DelaySettings delay) {
        addRow(index, label, description);
        Button button = addRenderableWidget(Button.builder(Component.literal(delay.modeLabel()), pressed -> {
            if (delay.usesRandomDelay()) {
                delay.randomized = false;
                delay.fixedMode = false;
            } else {
                delay.randomized = true;
                delay.fixedMode = false;
            }
            pressed.setMessage(Component.literal(delay.modeLabel()));
            save();
        }).bounds(controlX(), rowY(index), controlWidth, ROW_HEIGHT).build());
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(description)));
    }

    private static Component onOff(boolean value) {
        return Component.literal(value ? "ON" : "OFF");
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

    private void buildDelayPage(DelaySettings delay, boolean right) {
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
        ConfigSlider[] pair = new ConfigSlider[2];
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

    private ConfigSlider addPairedSlider(int index, String label, String description, int initial, IntConsumer onChange) {
        addRow(index, label, description);
        ConfigSlider slider = new ConfigSlider(controlX(), rowY(index), controlWidth, 0, MAX_DELAY, 1, initial, onChange);
        addRenderableWidget(slider);
        slider.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(description)));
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

    private final ConfigSlider[][] timingPair = new ConfigSlider[2][2];

    private void updateMin(DelaySettings delay, boolean left, int value) {
        delay.minDelayMs = value;
        if (delay.maxDelayMs < value) {
            delay.maxDelayMs = value;
            ConfigSlider max = timingPair[left ? 0 : 1][1];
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
            ConfigSlider min = timingPair[left ? 0 : 1][0];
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
        Button button = addRenderableWidget(Button.builder(Component.literal(config().hudPosition.displayName()), pressed -> {
            config().hudPosition = config().hudPosition.next();
            pressed.setMessage(Component.literal(config().hudPosition.displayName()));
            save();
        }).bounds(controlX(), rowY(4), controlWidth, ROW_HEIGHT).build());
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Cycle the HUD anchor position.")));
    }

    private void save() {
        runtime.saveConfig();
    }

    @Override
    public void onClose() {
        save();
        super.onClose();
    }

    // ---------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);

        // Panel shadow and dark translucent body.
        graphics.fill(panelX + 3, panelY + 3, panelX + panelWidth + 3, panelY + panelHeight + 3, 0x60000000);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, COLOR_PANEL);
        outline(graphics, panelX, panelY, panelWidth, panelHeight, COLOR_BORDER_OUTER);
        outline(graphics, panelX + 1, panelY + 1, panelWidth - 2, panelHeight - 2, COLOR_BORDER_INNER);

        // Sidebar tint, header separator, vertical divider and footer separator.
        int headerLine = panelY + 22;
        graphics.fill(panelX + 2, panelY + 2, panelX + sidebarWidth, panelY + panelHeight - 2, COLOR_SIDEBAR);
        graphics.fill(panelX + 3, headerLine, panelX + panelWidth - 3, headerLine + 1, COLOR_SEPARATOR);
        graphics.fill(panelX + sidebarWidth + 2, panelY + 27, panelX + sidebarWidth + 3, panelY + panelHeight - 7, COLOR_SEPARATOR);
        graphics.fill(panelX + 6, footerLineY, panelX + panelWidth - 6, footerLineY + 1, COLOR_SEPARATOR);

        // Subtle help strip background.
        if (selectedCategory != Category.ABOUT) {
            graphics.fill(contentX - 4, helpY, panelX + panelWidth - 6, helpY + helpHeight, 0x40000000);
        }
    }

    private static void outline(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + 1, color);
        graphics.fill(x, y + height - 1, x + width, y + height, color);
        graphics.fill(x, y + 1, x + 1, y + height - 1, color);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);

        // Header labels.
        graphics.text(font, "TickChain", panelX + 9, panelY + 8, COLOR_ACCENT, true);
        graphics.text(font, selectedCategory.label, contentX, panelY + 8, COLOR_TEXT, true);
        String corner = "v1.0.0";
        graphics.text(font, corner, panelX + panelWidth - 9 - font.width(corner), panelY + 8, COLOR_MUTED, true);

        // Selected tab accent bar, drawn over the native highlighted tab button.
        int selectedIndex = selectedCategory.ordinal();
        int accentY = tabY + selectedIndex * tabPitch;
        graphics.fill(tabX + 1, accentY + 2, tabX + 3, accentY + ROW_HEIGHT - 2, COLOR_ACCENT);

        // Setting labels and hovered-row detection.
        Row hovered = null;
        for (Row row : rows) {
            int labelWidth = row.width - controlWidth - 6;
            String label = font.plainSubstrByWidth(row.label, Math.max(10, labelWidth));
            graphics.text(font, label, row.x, row.y + 6, COLOR_TEXT, true);
            if (mouseX >= row.x && mouseX < row.x + row.width && mouseY >= row.y && mouseY < row.y + row.height) {
                hovered = row;
            }
        }

        if (selectedCategory == Category.ABOUT) {
            drawAbout(graphics);
            return;
        }

        String help = hovered != null ? hovered.description : defaultSummary();
        int helpColor = hovered != null ? COLOR_TEXT : COLOR_MUTED;
        graphics.textWithWordWrap(font, Component.literal(help), contentX, helpY + 3, contentWidth, helpColor, true);
    }

    private String defaultSummary() {
        return switch (selectedCategory) {
            case GENERAL -> "Axe history " + config().axeHistoryMs + " ms | Activation " + config().activationMs + " ms";
            case LEFT_CLICK -> "Left click: " + config().left.summary() + " (" + config().left.modeLabel().toLowerCase() + ")";
            case RIGHT_CLICK -> "Right click: " + config().right.summary() + " (" + config().right.modeLabel().toLowerCase() + ")";
            case INPUT_TIMING -> "L " + config().left.summary() + " " + config().left.modeLabel().toLowerCase()
                    + " | R " + config().right.summary() + " " + config().right.modeLabel().toLowerCase()
                    + " | " + MAX_DELAY + " ms limit";
            case HUD -> "HUD " + (config().hudEnabled ? "on" : "off") + " | " + config().hudPosition.displayName();
            case ABOUT -> "Settings save automatically.";
        };
    }

    private void drawAbout(GuiGraphicsExtractor graphics) {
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
            for (var line : font.split(Component.literal(paragraph), contentWidth)) {
                if (y + 9 > limit) {
                    return;
                }
                graphics.text(font, line, contentX, y, COLOR_TEXT, true);
                y += 10;
            }
            y += 4;
        }
    }
}
