package com.drehverschluss.lexiscope;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge entry point for both sides. It also runs on a dedicated server, so it must never touch client classes;
 * everything client-side belongs in {@link LexiscopeNeoForgeClient}.
 */
@Mod(Constants.MOD_ID)
public class LexiscopeNeoForge {
    public LexiscopeNeoForge(IEventBus modEventBus, ModContainer modContainer) {
    }
}
