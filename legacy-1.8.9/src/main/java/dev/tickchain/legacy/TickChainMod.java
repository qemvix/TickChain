package dev.tickchain.legacy;

import dev.tickchain.core.ConfigStore;
import java.io.File;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

/** Client-only Forge 1.8.9 entry point for TickChain. */
@Mod(
        modid = TickChainRuntime.MOD_ID,
        name = "TickChain",
        version = "1.0.0",
        acceptedMinecraftVersions = "[1.8.9]",
        clientSideOnly = true)
public final class TickChainMod {
    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        File configFile = new File(event.getModConfigurationDirectory(), ConfigStore.FILE_NAME);
        ConfigStore store = new ConfigStore(configFile.toPath());
        TickChainRuntime.initialize(store);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        TickChainRuntime runtime = TickChainRuntime.getInstance();
        runtime.registerKeyBinding();
        MinecraftForge.EVENT_BUS.register(runtime);
        TickChainRuntime.LOGGER.info("TickChain loaded for Minecraft 1.8.9 (config: {})", runtime.store().file());
    }
}
