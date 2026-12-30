package dev.tickchain.legacy;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Sidebar category button that keeps the vanilla highlighted button texture while selected. */
final class LegacyTabButton extends LegacyActionButton {
    private final boolean selected;

    LegacyTabButton(int id, int x, int y, int width, int height, boolean selected,
                    Supplier<String> labelSupplier, Consumer<LegacyActionButton> action) {
        super(id, x, y, width, height, labelSupplier, action);
        this.selected = selected;
    }

    @Override
    protected int getHoverState(boolean mouseOver) {
        if (!this.enabled) {
            return 0;
        }
        return this.selected || mouseOver ? 2 : 1;
    }
}
