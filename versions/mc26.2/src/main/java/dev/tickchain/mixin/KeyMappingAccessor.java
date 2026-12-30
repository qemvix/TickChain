package dev.tickchain.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets TickChain inspect and consume only an already-queued single hotbar slot key click. */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("clickCount")
    int tickchain$getClickCount();

    @Accessor("clickCount")
    void tickchain$setClickCount(int count);
}
