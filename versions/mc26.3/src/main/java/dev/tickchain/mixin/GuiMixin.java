package dev.tickchain.mixin;

import dev.tickchain.TickChainRuntime;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.jspecify.annotations.Nullable;

/** Opening any GUI immediately cancels pending duplicates and press tokens. */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "setScreen", at = @At("HEAD"))
    private void tickchain$onScreenOpening(@Nullable Screen screen, CallbackInfo ci) {
        TickChainRuntime runtime = TickChainRuntime.getInstance();
        if (runtime != null) {
            runtime.onScreenOpening(screen);
        }
    }
}
