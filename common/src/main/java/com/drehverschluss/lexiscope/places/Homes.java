package com.drehverschluss.lexiscope.places;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Where a boss waits for the player. Its values are the ones of its own place, wherever the player asks for them.
 *
 * @param spots empty if it can be anywhere
 * @param abroad for a boss that can be anywhere, but usually in another dimension than the player is in now
 */
public record Homes(List<Spot> spots, List<Spot> abroad) {
    /** @param reduce leaves only one of all places that are the same */
    public static Homes of(MinecraftServer server, CodexMob boss, Optional<PlaceIndex.Known> known, java.util.function.UnaryOperator<List<Spot>> reduce) {
        List<Spot> spots = new ArrayList<>();
        for (Place place : known.map(PlaceIndex.Known::places).orElse(List.of())) {
            ServerLevel level = place.dimension().map(id -> server.getLevel(ResourceKey.create(Registries.DIMENSION, id))).orElse(null);
            if (level != null) spots.addAll(spots(level, boss.type(), place));
        }
        ServerLevel own = boss.files().flatMap(files -> files.entry().dimension()).map(id -> server.getLevel(ResourceKey.create(Registries.DIMENSION, id))).orElse(null);
        return new Homes(reduce.apply(spots), own == null ? List.of() : reduce.apply(biomes(level(own)).map(biome -> Spot.somewhere(own, Optional.empty(), Optional.of(biome))).toList()));
    }

    private static Stream<Holder<Biome>> level(ServerLevel level) {
        return level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream();
    }

    private static Stream<Holder<Biome>> biomes(Stream<Holder<Biome>> biomes) {
        return biomes.filter(biome -> biome.unwrapKey().isPresent());
    }

    private static List<Spot> spots(ServerLevel level, EntityType<?> type, Place place) {
        return switch (place.type()) {
            case SUMMONED -> List.of();
            case BIOME -> List.of(Spot.somewhere(level, Optional.empty(), holder(level, Registries.BIOME, place.id().orElseThrow())));
            case STRUCTURE -> {
                Optional<Holder<Structure>> structure = holder(level, Registries.STRUCTURE, place.id().orElseThrow());
                // Nobody knows in which of its biomes the next one stands.
                List<Spot> all = structure.stream().flatMap(one -> biomes(one.value().biomes().stream())).map(biome -> Spot.somewhere(level, structure, Optional.of(biome))).toList();
                yield all.isEmpty() ? List.of(Spot.somewhere(level, structure, Optional.empty())) : all;
            }
            case NATURAL -> {
                // The fight is always at the same place.
                if (type == EntityType.ENDER_DRAGON && level.getDragonFight() != null) yield List.of(Spot.somewhere(level, Optional.empty(), Optional.of(level.getUncachedNoiseBiome(0, 16, 0))));
                List<Holder<Biome>> all = biomes(level(level)).toList();
                List<Holder<Biome>> listed = all.stream().filter(biome -> biome.value().getMobSettings().getMobs(type.getCategory()).unwrap().stream().anyMatch(spawn -> spawn.type == type)).toList();
                yield (listed.isEmpty() ? all : listed).stream().map(biome -> Spot.somewhere(level, Optional.empty(), Optional.of(biome))).toList();
            }
        };
    }

    private static <T> Optional<Holder<T>> holder(ServerLevel level, ResourceKey<? extends net.minecraft.core.Registry<T>> registry, ResourceLocation id) {
        return level.registryAccess().registryOrThrow(registry).getHolder(ResourceKey.create(registry, id)).map(holder -> holder);
    }

    /** @param player who is asking, null before anybody is there */
    public List<Spot> spots(MinecraftServer server, @Nullable ServerPlayer player) {
        if (!spots.isEmpty()) return spots;
        if (player != null && (abroad.isEmpty() || abroad.getFirst().level() == player.serverLevel())) return List.of(Spot.at(player.serverLevel(), player.blockPosition()));
        return abroad.isEmpty() ? List.of(Spot.somewhere(server.overworld(), Optional.empty(), Optional.empty())) : abroad;
    }
}
