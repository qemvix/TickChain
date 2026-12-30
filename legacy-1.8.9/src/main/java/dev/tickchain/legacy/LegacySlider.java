package dev.tickchain.legacy;

import dev.tickchain.core.TickChainConfig;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;

/**
 * Integer, step-snapped slider built on 1.8.9's native GuiButton texture. It mirrors the vanilla
 * GuiOptionSlider drawing and drag behavior: the native slider body/handle textures are used,
 * clicking sets the value, dragging updates it, and the label always shows the current ms value.
 */
final class LegacySlider extends GuiButton {
    private final int min;
    private final int max;
    private final int step;
    private final IntConsumer onChange;
    private int current;
    private float sliderValue;
    private boolean dragging;

    LegacySlider(int id, int x, int y, int width, int min, int max, int step, int initial, IntConsumer onChange) {
        super(id, x, y, width, 20, "");
        this.min = min;
        this.max = max;
        this.step = Math.max(1, step);
        this.onChange = onChange;
        this.current = snap(initial);
        this.sliderValue = progressOf(this.current);
        updateDisplay();
    }

    private float progressOf(int value) {
        if (this.max <= this.min) {
            return 0.0F;
        }
        return (float) (TickChainConfig.clamp(value, this.min, this.max) - this.min) / (float) (this.max - this.min);
    }

    private int snap(int value) {
        int clamped = TickChainConfig.clamp(value, this.min, this.max);
        int steps = Math.round((clamped - this.min) / (float) this.step);
        return TickChainConfig.clamp(this.min + steps * this.step, this.min, this.max);
    }

    private void updateDisplay() {
        this.displayString = this.current + " ms";
    }

    /** Updates the displayed value without firing onChange, used to keep paired sliders valid. */
    void setDisplayedValue(int newValue) {
        this.current = snap(newValue);
        this.sliderValue = progressOf(this.current);
        updateDisplay();
    }

    int currentValue() {
        return this.current;
    }

    private void applyMouse(int mouseX) {
        float value = (float) (mouseX - (this.xPosition + 4)) / (float) (this.width - 8);
        value = value < 0.0F ? 0.0F : (value > 1.0F ? 1.0F : value);
        int raw = (int) Math.round(this.min + value * (this.max - this.min));
        int snapped = snap(raw);
        int previous = this.current;
        this.current = snapped;
        this.sliderValue = progressOf(snapped);
        updateDisplay();
        if (snapped != previous) {
            onChange.accept(snapped);
        }
    }

    @Override
    protected int getHoverState(boolean mouseOver) {
        // Same as vanilla GuiOptionSlider: the slider always uses the plain body texture.
        return 0;
    }

    @Override
    protected void mouseDragged(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible) {
            return;
        }
        if (this.dragging) {
            applyMouse(mouseX);
        }
        mc.getTextureManager().bindTexture(buttonTextures);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        int knob = this.xPosition + (int) (this.sliderValue * (float) (this.width - 8));
        this.drawTexturedModalRect(knob, this.yPosition, 0, 66, 4, 20);
        this.drawTexturedModalRect(knob + 4, this.yPosition, 196, 66, 4, 20);
    }

    @Override
    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
        if (super.mousePressed(mc, mouseX, mouseY)) {
            this.dragging = true;
            applyMouse(mouseX);
            return true;
        }
        return false;
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY) {
        this.dragging = false;
    }
}
