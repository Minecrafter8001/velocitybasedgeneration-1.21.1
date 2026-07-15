package com.minecrafter.vbg;

import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

public final class CompatibilityBootstrap {
    private CompatibilityBootstrap() {
    }

    public static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            var resolvedMode = PriorityController.get().getResolvedMode();
            if (Config.DEBUG_MODE.get()) {
                VelocityBasedgeneration.LOGGER.info(
                    "VBG compatibility: configured={}, resolved={}, lithiumLoaded={}, c2meLoaded={}",
                    Config.COMPATIBILITY_MODE.get(),
                    resolvedMode,
                    ModList.get().isLoaded("lithium"),
                    ModList.get().isLoaded("c2me")
                );
            }
        });
    }
}