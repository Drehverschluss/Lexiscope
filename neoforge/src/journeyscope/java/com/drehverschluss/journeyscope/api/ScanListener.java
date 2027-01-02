package com.drehverschluss.journeyscope.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Only the outside of the class with this name in Journeyscope, to compile against. */
public interface ScanListener {
    void onTiersRaised(ServerPlayer player, ResourceLocation structure, ScanTiers tiers);

    void onReset(ServerPlayer player);
}
