package dev.tickchain.gui;

import dev.tickchain.core.TickChainConfig;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/**
 * Integer, step-snapped slider built on Minecraft's native AbstractSliderButton. Values are
 * always kept inside [min, max] and aligned to step; the label shows the live value in ms.
 */
final class ConfigSlider extends AbstractSliderButton {
    private final int min;
    private final int max;
    private final int step;
    private final IntConsumer onChange;
    private int current;

    ConfigSlider(int x, int y, int width, int min, int max, int step, int initial, IntConsumer onChange) {
        super(x, y, width, 20, Component.empty(), progressOf(initial, min, max));
        this.min = min;
        this.max = max;
        this.step = Math.max(1, step);
        this.onChange = onChange;
        this.current = snap(initial);
        this.value = progressOf(this.current, min, max);
        updateMessage();
    }

    private static double progressOf(int value, int min, int max) {
        if (max <= min) {
            return 0.0;
        }
        double clamped = TickChainConfig.clamp(value, min, max);
        return (clamped - min) / (double) (max - min);
    }

    private int snap(int value) {
        int clamped = TickChainConfig.clamp(value, min, max);
        int steps = Math.round((clamped - min) / (float) step);
        return TickChainConfig.clamp(min + steps * step, min, max);
    }

    /** Updates the displayed value without firing onChange (used to keep paired sliders valid). */
    void setDisplayedValue(int newValue) {
        this.current = snap(newValue);
        this.value = progressOf(this.current, min, max);
        updateMessage();
    }

    int currentValue() {
        return current;
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.literal(current + " ms"));
    }

    @Override
    protected void applyValue() {
        int raw = (int) Math.round(min + value * (max - min));
        int snapped = snap(raw);
        this.current = snapped;
        this.value = progressOf(snapped, min, max);
        updateMessage();
        onChange.accept(snapped);
    }
}
