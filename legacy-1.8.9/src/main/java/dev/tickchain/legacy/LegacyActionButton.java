package dev.tickchain.legacy;

import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiButton;

/** Native 1.8.9 GuiButton with a live label and a safe immediate action callback. */
class LegacyActionButton extends GuiButton {
    private final Supplier<String> labelSupplier;
    private final Consumer<LegacyActionButton> action;

    LegacyActionButton(int id, int x, int y, int width, int height, Supplier<String> labelSupplier,
                       Consumer<LegacyActionButton> action) {
        super(id, x, y, width, height, labelSupplier.get());
        this.labelSupplier = labelSupplier;
        this.action = action;
    }

    void activate() {
        action.accept(this);
        refreshLabel();
    }

    void refreshLabel() {
        this.displayString = labelSupplier.get();
    }
}
