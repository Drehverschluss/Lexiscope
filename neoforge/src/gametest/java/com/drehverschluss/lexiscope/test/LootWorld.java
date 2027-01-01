package com.drehverschluss.lexiscope.test;

import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.tiers.WorldTier;
import net.minecraft.server.level.ServerPlayer;

/** Only touched with Apotheosis. */
final class LootWorld {
    private LootWorld() {}

    /** No invader may come instead of the mob that is looked at. */
    static void prepare(ServerPlayer player, int tier) {
        WorldTier.setTier(player, WorldTier.values()[tier]);
        player.setData(Apoth.Attachments.INVADER_COOLDOWN, Long.MAX_VALUE);
    }
}
