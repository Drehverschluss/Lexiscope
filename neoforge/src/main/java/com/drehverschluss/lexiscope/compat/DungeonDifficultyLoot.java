package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.drops.DropSource;
import net.minecraft.server.MinecraftServer;

/** Dungeon Difficulty, tested with 3.9.2: its loot modifier only makes the items stronger that come anyway. No class of the mod is touched. */
final class DungeonDifficultyLoot implements DropSource {
    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {}

    @Override
    public boolean knowsModifier(String type) {
        return type.equals("dungeon_difficulty:local_scaling");
    }
}
