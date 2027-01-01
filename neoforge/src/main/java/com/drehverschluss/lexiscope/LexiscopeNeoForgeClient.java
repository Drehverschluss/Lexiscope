package com.drehverschluss.lexiscope;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/** NeoForge client entry point. This class is never loaded on a dedicated server. */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public class LexiscopeNeoForgeClient {
    public LexiscopeNeoForgeClient(IEventBus modEventBus, ModContainer modContainer) {
    }
}
