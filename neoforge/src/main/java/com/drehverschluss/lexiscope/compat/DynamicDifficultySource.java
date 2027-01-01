package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.places.Spot;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import dev.muon.dynamic_difficulty.LevelingSystem;
import dev.muon.dynamic_difficulty.api.BiomeBonus;
import dev.muon.dynamic_difficulty.api.LevelingAPI;
import dev.muon.dynamic_difficulty.api.PlayerLevelProvider;
import dev.muon.dynamic_difficulty.api.StructureBonus;
import dev.muon.dynamic_difficulty.attribute.ModAttributes;
import dev.muon.dynamic_difficulty.config.ConfigSync;
import dev.muon.dynamic_difficulty.config.Configs;
import dev.muon.dynamic_difficulty.data.DimensionLevelingSettingsStore;
import dev.muon.dynamic_difficulty.data.EntityLevelingSettingsStore;
import dev.muon.dynamic_difficulty.data.LocationLevelingSettingsStore;
import dev.muon.dynamic_difficulty.settings.DimensionLevelingSettings;
import dev.muon.dynamic_difficulty.settings.EntityLevelingSettings;
import dev.muon.dynamic_difficulty.settings.LevelingSettings;
import dev.muon.dynamic_difficulty.settings.LocationLevelingSettings.RawSettings;
import dev.muon.dynamic_difficulty.util.LevelingUtils;
import dev.muon.dynamic_difficulty.util.LocationBonusUtils;
import dev.muon.dynamic_difficulty.util.LocationBonusUtils.ResolvedLocation;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Levels of Dynamic Difficulty, tested with 1.3.8. In the game they come with the {@code EntityJoinLevelEvent}, after everything else. The level of a mob depends on
 * settings of its dimension, biome and structure, on its own, and on the players nearby, like in {@code LevelingSystem.calculateLevel}.
 */
final class DynamicDifficultySource implements StrengthSource {
    private static final String MOD = "dynamic_difficulty";
    private static final TagKey<EntityType<?>> FIXED = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(MOD, "fixed_level_entities"));

    DynamicDifficultySource() {
        // Fails right away if one of them is not there. The attributes only get their place in the registry later.
        List.of(LevelingAPI.class, LevelingSystem.class, LocationBonusUtils.class, LevelingUtils.class, ResolvedLocation.class, LocationLevelingSettingsStore.BIOMES, LocationLevelingSettingsStore.STRUCTURES,
                ModAttributes.class, EntityLevelingSettingsStore.class, DimensionLevelingSettingsStore.class, PlayerLevelProvider.class);
    }

    @Override
    public String name() {
        return "Dynamic Difficulty";
    }

    @Override
    public String state() {
        return Connections.version(MOD) + " " + ConfigSync.getAttributeBonuses().entrySet().stream().map(bonus -> bonus.getKey().location() + bonus.getValue().operation().getSerializedName() + bonus.getValue().amount())
                .sorted().collect(Collectors.joining(","));
    }

    @Override
    public Optional<Range> levels(Mob mob, Spot spot, @Nullable ServerPlayer player) {
        if (!LevelingAPI.canHaveLevel(mob)) return Optional.empty();
        ResolvedLocation at = at(spot);
        LevelingSettings settings = settings(mob, at);
        if (mob.getType().is(FIXED)) return Optional.of(Range.of(Math.max(0, settings.startingLevel())));
        int players = !settings.appliesPlayerBonus() ? 0 : spot.isExact() ? LevelingSystem.getLevelsFromNearbyPlayers(spot.level(), mob) : player == null || !Configs.SYNC.applyPlayerBasedLeveling.get() ? 0
                : LevelingSystem.scalePlayerBonus(PlayerLevelProvider.sumBonusLevels(List.of(player)), settings);
        // Somewhere unknown: as if it were at the spawn point and at the sea level, where distance and depth add nothing.
        BlockPos place = spot.isExact() ? spot.place() : LevelingUtils.getEffectiveSpawnPos(spot.level(), at.dimension()).atY(at.dimension().seaLevel());
        int base = LevelingUtils.calculateBaseEntityLevel(spot.level(), place, settings, at.dimension());
        int low = level(base, settings, at, players), high = level(base + Math.max(0, settings.randomLevelBonus()), settings, at, players);
        if (!spot.isExact()) {
            if (settings.levelsPerDistance() > 0 && settings.maxLevel() > 1) high = Math.max(high, level(settings.maxLevel(), settings, at, players));
            else if (settings.levelsPerDistance() <= 0 && settings.levelsPerDepth() > 0) {
                int depth = at.dimension().seaLevel() - spot.level().getMinBuildHeight();
                high = Math.max(high, level(base + Math.max(0, settings.randomLevelBonus()) + (int) (Math.max(0, depth) * settings.levelsPerDepth()), settings, at, players));
            }
        }
        return Optional.of(new Range(low, high));
    }

    private static int level(int base, LevelingSettings settings, ResolvedLocation at, int players) {
        return LevelingUtils.calculateFinalLevel(base, settings, at.structureBonus(), at.biomeBonus(), players);
    }

    private static LevelingSettings settings(Mob mob, ResolvedLocation at) {
        EntityLevelingSettings own = EntityLevelingSettingsStore.get(mob.getType(), at.settings());
        return own != null ? own : at.settings();
    }

    @Override
    public Object sameAs(Mob mob, Spot spot) {
        ResolvedLocation at = at(spot);
        // Without the names of the places, only what they do.
        return List.of(settings(mob, at), at.biomeBonus().nonBypassingBonus(), at.biomeBonus().bypassingBonus(), at.structureBonus().nonBypassingBonus(), at.structureBonus().bypassingBonus());
    }

    /** The same as {@code LocationBonusUtils.resolveLocation}, also for a place nobody knows exactly. */
    private static ResolvedLocation at(Spot spot) {
        if (spot.isExact()) return LocationBonusUtils.resolveLocation(spot.level(), spot.place());
        DimensionLevelingSettings dimension = DimensionLevelingSettingsStore.get(spot.level());
        List<RawSettings> biome = matching(spot, spot.biome(), LocationLevelingSettingsStore.BIOMES, Registries.BIOME), structure = matching(spot, spot.structure(), LocationLevelingSettingsStore.STRUCTURES, Registries.STRUCTURE);
        RawSettings fromBiome = biome.stream().reduce(RawSettings::merge).orElse(null), fromStructure = structure.stream().reduce(RawSettings::merge).orElse(null);
        LevelingSettings settings = dimension;
        if (fromBiome != null) settings = fromBiome.resolve(settings);
        if (fromStructure != null) settings = fromStructure.resolve(settings);
        return new ResolvedLocation(dimension, settings, fromBiome, fromStructure, new BiomeBonus(null, best(biome, false), best(biome, true)), new StructureBonus(null, best(structure, false), best(structure, true)));
    }

    private static <T> List<RawSettings> matching(Spot spot, Optional<Holder<T>> place, LocationLevelingSettingsStore<T> store, ResourceKey<Registry<T>> registry) {
        return place.flatMap(Holder::unwrapKey).map(key -> store.getMatching(key.location(), spot.level().registryAccess().registryOrThrow(registry))).orElse(List.of());
    }

    private static int best(List<RawSettings> all, boolean bypassing) {
        return all.stream().filter(one -> one.bypassesCap() == bypassing).mapToInt(RawSettings::levelBonus).filter(bonus -> bonus > 0).max().orElse(0);
    }

    @Override
    public List<Bonus> bonuses(Mob mob, Situation now) {
        if (now.levels().isEmpty() || !LevelingAPI.canHaveLevel(mob)) return List.of();
        Range levels = now.levels().get();
        Component name = Component.translatable("lexiscope.part.level", levels.isFixed() ? String.valueOf(now.level()) : (int) levels.min() + "–" + (int) levels.max());
        return List.of(new Bonus("level", name, Component.translatable("lexiscope.screen.level"), false, one -> LevelingAPI.setAndUpdateLevel(one, now.level())));
    }

    @Override
    public void setLevel(Mob mob, int level) {
        if (LevelingAPI.canHaveLevel(mob)) LevelingAPI.setAndUpdateLevel(mob, level);
    }

    /** These two change every hit of the mob, also one whose damage is fixed in its code ({@code LivingEntityMixin} of the mod). */
    @Override
    public double hit(Mob mob, double damage) {
        return (damage + mob.getAttributeValue(ModAttributes.DAMAGE_BONUS)) * (1 + mob.getAttributeValue(ModAttributes.DAMAGE_MULTIPLIER));
    }

    @Override
    public Optional<Predicate<ResourceLocation>> modifiers() {
        return Optional.of(id -> id.getNamespace().equals(MOD));
    }
}
