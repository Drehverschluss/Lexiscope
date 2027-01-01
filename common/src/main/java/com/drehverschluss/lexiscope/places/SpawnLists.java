package com.drehverschluss.lexiscope.places;

import com.drehverschluss.lexiscope.data.MobEntry.Place;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;

/** What the game itself looks at when it lets mobs appear: the lists of biomes and structures, with the changes of all mods. */
public final class SpawnLists implements PlaceSource {
    /** A mob in this share of all biomes of a dimension is simply "almost everywhere" there. */
    private static final double ALMOST_ALL = 0.75;

    private final WorldPlaces world;

    SpawnLists(WorldPlaces world) {
        this.world = world;
    }

    @Override
    public PlaceOrigin origin() {
        return PlaceOrigin.FOUND;
    }

    @Override
    public void collect(MinecraftServer server, BiConsumer<ResourceLocation, Place> out) {
        Map<ResourceLocation, Set<ResourceLocation>> biomesOf = new TreeMap<>();
        server.registryAccess().registryOrThrow(Registries.BIOME).entrySet().forEach(biome -> {
            MobSpawnSettings settings = biome.getValue().getMobSettings();
            for (MobCategory category : MobCategory.values()) for (MobSpawnSettings.SpawnerData spawn : settings.getMobs(category).unwrap())
                biomesOf.computeIfAbsent(BuiltInRegistries.ENTITY_TYPE.getKey(spawn.type), key -> new TreeSet<>()).add(biome.getKey().location());
        });
        biomesOf.forEach((mob, biomes) -> summarize(biomes, world.biomes, place -> out.accept(mob, place)));
        server.registryAccess().registryOrThrow(Registries.STRUCTURE).entrySet().forEach(structure -> world.dimensionOf(structure.getKey().location()).ifPresent(dimension ->
                structure.getValue().spawnOverrides().values().forEach(list -> list.spawns().unwrap().forEach(spawn ->
                        out.accept(BuiltInRegistries.ENTITY_TYPE.getKey(spawn.type), new Place(Place.Kind.STRUCTURE, Optional.of(structure.getKey().location()), Optional.of(dimension)))))));
    }

    /** Single biomes, or the whole dimension where it is nearly all of them. Biomes no dimension has are left out. */
    public static void summarize(Set<ResourceLocation> biomes, Map<ResourceLocation, Set<ResourceLocation>> dimensions, java.util.function.Consumer<Place> out) {
        dimensions.forEach((dimension, all) -> {
            Set<ResourceLocation> here = new TreeSet<>(biomes);
            here.retainAll(all);
            if (here.isEmpty()) return;
            if (here.size() >= all.size() * ALMOST_ALL) out.accept(new Place(Place.Kind.NATURAL, Optional.empty(), Optional.of(dimension)));
            else here.forEach(biome -> out.accept(new Place(Place.Kind.BIOME, Optional.of(biome), Optional.of(dimension))));
        });
    }
}
