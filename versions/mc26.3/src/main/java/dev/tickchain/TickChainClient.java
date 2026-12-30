package dev.tickchain;

import dev.tickchain.core.ConfigStore;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;

/** Client entrypoint for TickChain on Minecraft 26.3. */
public final class TickChainClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ConfigStore store = new ConfigStore(FabricLoader.getInstance().getConfigDir().resolve(ConfigStore.FILE_NAME));
        TickChainRuntime runtime = TickChainRuntime.initialize(store);
        runtime.registerKeyBinding();
        ClientTickEvents.END_CLIENT_TICK.register(runtime::onEndTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(runtime::onClientStopping);
        HudElementRegistry.addLast(runtime.hudId(), runtime::renderHud);
        TickChainRuntime.LOGGER.info("TickChain loaded for Minecraft 26.3 (config: {})", store.file());
    }
}
