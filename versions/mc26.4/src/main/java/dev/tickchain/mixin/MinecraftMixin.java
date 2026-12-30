package dev.tickchain.mixin;

import dev.tickchain.TickChainRuntime;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Anchors duplication to the real primary input dispatch in handleKeybinds and drains due
 * second inputs right after SDL input callbacks for the frame have been processed.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    /**
     * Wrap the left-click startAttack() call. The real attack runs first; only an executed
     * physical primary attack is allowed to schedule the second input.
     */
    @Redirect(
            method = "handleKeybinds",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;startAttack()Z"))
    private boolean tickchain$wrapStartAttack(Minecraft minecraft) {
        boolean executed = ((MinecraftInvoker) minecraft).tickchain$invokeStartAttack();
        TickChainRuntime runtime = TickChainRuntime.getInstance();
        if (runtime != null) {
            runtime.onPrimaryAttack(minecraft, executed);
        }
        return executed;
    }

    /**
     * Wrap the click-driven startUseItem() call (ordinal 0 is the keyUse.consumeClick loop,
     * ordinal 1 is the held-button auto-repeat path which must never schedule a duplicate).
     * The token set by MouseHandlerMixin is only consumed on the first call after a real press.
     */
    @Redirect(
            method = "handleKeybinds",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;startUseItem()V",
                    ordinal = 0))
    private void tickchain$wrapStartUseItem(Minecraft minecraft) {
        ((MinecraftInvoker) minecraft).tickchain$invokeStartUseItem();
        TickChainRuntime runtime = TickChainRuntime.getInstance();
        if (runtime != null) {
            runtime.onPrimaryUse(minecraft);
        }
    }

    /**
     * runTick processes queued SDL mouse/keyboard callbacks in runAllTasks, then ticks, then
     * renders. Dispatching right after runAllTasks gives the second input frame-rate resolution
     * and lets scroll-wheel and queued hotbar/key input land first. This is not a background
     * thread and does not sleep or block the client.
     */
    @Inject(
            method = "runTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;runAllTasks()V",
                    shift = At.Shift.AFTER))
    private void tickchain$dispatchDue(boolean advanceGameTime, CallbackInfo ci) {
        TickChainRuntime runtime = TickChainRuntime.getInstance();
        if (runtime != null) {
            runtime.dispatchDue(Minecraft.getInstance());
        }
    }
}
