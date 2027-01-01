package com.drehverschluss.lexiscope.places;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Which biomes and structures really exist in the dimensions of this server. */
final class WorldPlaces {
    /** Dimension to all biomes it can have. */
    final Map<ResourceLocation, Set<ResourceLocation>> biomes = new LinkedHashMap<>();
    private final Map<ResourceLocation, ResourceLocation> structures = new HashMap<>();

    WorldPlaces(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            Set<ResourceLocation> here = new HashSet<>();
            for (Holder<Biome> biome : level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes()) biome.unwrapKey().ifPresent(key -> here.add(key.location()));
            biomes.put(level.dimension().location(), here);
        }
        // A structure that is in no structure set is never built, some mods switch off vanilla structures like that.
        Set<Structure> built = new HashSet<>();
        server.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).forEach(set -> set.structures().forEach(entry -> built.add(entry.structure().value())));
        server.registryAccess().registryOrThrow(Registries.STRUCTURE).entrySet().forEach(entry -> {
            if (!built.contains(entry.getValue())) return;
            biomes.forEach((dimension, here) -> {
                if (entry.getValue().biomes().stream().anyMatch(biome -> biome.unwrapKey().map(key -> here.contains(key.location())).orElse(false)))
                    structures.putIfAbsent(entry.getKey().location(), dimension);
            });
        });
    }

    /** The dimension a structure is built in, empty if it is never built. */
    Optional<ResourceLocation> dimensionOf(ResourceLocation structure) {
        return Optional.ofNullable(structures.get(structure));
    }
}
