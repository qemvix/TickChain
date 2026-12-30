package dev.tickchain.mixin;

import dev.tickchain.TickChainRuntime;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks real physical mouse presses at the exact point where vanilla queues the click into the
 * KeyMapping click counter. Synthetic dispatches call startAttack/startUseItem directly and never
 * run through onButton, so they cannot set this token or schedule another duplicate.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(
            method = "onButton",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V",
                    shift = At.Shift.BEFORE))
    private void tickchain$onPhysicalPress(long handle, MouseButtonInfo rawButtonInfo, int action, CallbackInfo ci) {
        TickChainRuntime runtime = TickChainRuntime.getInstance();
        if (runtime != null) {
            runtime.onPhysicalPress(Minecraft.getInstance(), rawButtonInfo.button());
        }
    }
}
