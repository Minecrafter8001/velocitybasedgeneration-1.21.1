package com.minecrafter.vbg;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;

@Mod(VelocityBasedgeneration.MODID)
public class VelocityBasedgeneration {
    public static final String MODID = "velocitybasedgeneration";
    public static final Logger LOGGER = LogUtils.getLogger();

    public VelocityBasedgeneration(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        modEventBus.addListener(CompatibilityBootstrap::onCommonSetup);
    }
}
