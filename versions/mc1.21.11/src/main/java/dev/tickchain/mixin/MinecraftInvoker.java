package dev.tickchain.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes vanilla's private input dispatch routines to TickChain's guarded second input. */
@Mixin(Minecraft.class)
public interface MinecraftInvoker {
    @Invoker("startAttack")
    boolean tickchain$invokeStartAttack();

    @Invoker("startUseItem")
    void tickchain$invokeStartUseItem();
}
