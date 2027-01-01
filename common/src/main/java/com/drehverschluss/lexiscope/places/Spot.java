package com.drehverschluss.lexiscope.places;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Where the values of a mob are calculated for. Either a real block in the world, or only "somewhere in this structure", because nobody knows where the next one is.
 *
 * @param place only a stand-in if it is not exact
 * @param isExact whoever needs the structure or biome can look at the place
 * @param structure only if it is not exact
 * @param biome only if it is not exact
 */
public record Spot(ServerLevel level, BlockPos place, boolean isExact, Optional<Holder<Structure>> structure, Optional<Holder<Biome>> biome) {
    public static Spot at(ServerLevel level, BlockPos place) {
        return new Spot(level, place, true, Optional.empty(), Optional.empty());
    }

    public static Spot somewhere(ServerLevel level, Optional<Holder<Structure>> structure, Optional<Holder<Biome>> biome) {
        return new Spot(level, level.getSharedSpawnPos(), false, structure, biome);
    }
}
