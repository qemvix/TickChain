package dev.tickchain.mixin;

import dev.tickchain.TickChainRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.jspecify.annotations.Nullable;

/** 1.21.11 owns the active screen on Minecraft itself; opening any screen cancels pending input. */
@Mixin(Minecraft.class)
public abstract class GuiMixin {
    @Inject(method = "setScreen", at = @At("HEAD"))
    private void tickchain$onScreenOpening(@Nullable Screen screen, CallbackInfo ci) {
        TickChainRuntime runtime = TickChainRuntime.getInstance();
        if (runtime != null) {
            runtime.onScreenOpening(screen);
        }
    }
}
