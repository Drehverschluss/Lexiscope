package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Names;
import com.drehverschluss.lexiscope.places.Spot;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import com.google.gson.Gson;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.dungeon_difficulty.DungeonDifficulty;
import net.dungeon_difficulty.config.Config;
import net.dungeon_difficulty.logic.Difficulty;
import net.dungeon_difficulty.logic.DifficultyTypes;
import net.dungeon_difficulty.logic.EntityScaling;
import net.dungeon_difficulty.logic.PatternMatching;
import net.dungeon_difficulty.logic.PerPlayerDifficulty;
import net.dungeon_difficulty.logic.ScalingGoal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;

/**
 * Bonuses of Dungeon Difficulty for the dimension, zone and dungeon, and for every further player. Tested with 3.9.2. The mod has no API: it finds the difficulty of a
 * place itself ({@code PatternMatching.getDifficultyResult}) and puts the bonuses on the mob itself ({@code EntityScaling.apply}), so whatever add-ons change in there also
 * counts here: Dungeon Difficulty Addition lets the bonuses begin at level 2. In the game they come right before the {@code EntityJoinLevelEvent}.
 */
final class DungeonDifficultySource implements StrengthSource {
    private static final String MOD = "dungeon_difficulty";
    private static final ResourceLocation PLACE = ResourceLocation.fromNamespaceAndPath(MOD, "location"), PLAYERS = ResourceLocation.fromNamespaceAndPath(MOD, "per_player");

    /** Private in the mod. It says in which structures a place is, for a boss that is known without having its structure in the world. */
    private final Field structures;
    /** Private too: puts the bonuses on a mob. */
    private final Method apply;
    @Nullable
    private Config seen;
    private String settings = "";

    DungeonDifficultySource() throws IllegalStateException {
        List.of(DifficultyTypes.resolved, PerPlayerDifficulty.class, ScalingGoal.ENTITY, PatternMatching.LocationData.class, PatternMatching.EntityData.class);
        try {
            structures = PatternMatching.StructureCache.class.getDeclaredField("containing");
            structures.setAccessible(true);
            apply = EntityScaling.class.getDeclaredMethod("apply", PatternMatching.EntityScaleResult.class, LivingEntity.class);
            apply.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String name() {
        return "Dungeon Difficulty";
    }

    private static Config config() {
        return DungeonDifficulty.config.value;
    }

    @Override
    public String state() {
        if (config() != seen) {
            seen = config();
            Gson gson = new Gson();
            settings = Connections.version(MOD) + " " + Integer.toHexString((gson.toJson(seen.dimensions) + gson.toJson(seen.difficulty_types) + gson.toJson(seen.per_player_difficulty)).hashCode());
        }
        return settings;
    }

    /** As the mod scales loot: a zone can have a difficulty for its mobs and none for its loot. */
    @Override
    public OptionalInt lootLevel(Mob mob, Spot spot) {
        Difficulty difficulty = difficulty(spot, mob.getLootTable().location(), ScalingGoal.LOOT);
        return difficulty == null || !difficulty.isValid() || !difficulty.allowsLootScaling() ? OptionalInt.empty() : OptionalInt.of(difficulty.rewardLevel());
    }

    @Nullable
    private Difficulty difficulty(Mob mob, Spot spot) {
        return difficulty(spot, PatternMatching.EntityData.create(mob).entityId(), ScalingGoal.ENTITY);
    }

    @Nullable
    private Difficulty difficulty(Spot spot, ResourceLocation what, ScalingGoal goal) {
        PatternMatching.LocationData place;
        if (spot.isExact()) place = PatternMatching.LocationData.create(spot.level(), spot.place());
        else {
            PatternMatching.StructureCache known = new PatternMatching.StructureCache();
            try {
                structures.set(known, spot.structure().stream().map(one -> new PatternMatching.ContainingStructure(one, new ChunkPos(spot.place()))).toList());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
            place = new PatternMatching.LocationData(spot.level().dimension().location(), spot.place(), new PatternMatching.BiomeData(spot.biome().orElse(null)), known);
        }
        PatternMatching.DifficultySearchResult result = PatternMatching.getDifficultyResult(place, what, goal, spot.level());
        return result == null ? null : result.difficulty();
    }

    @Override
    public Object sameAs(Mob mob, Spot spot) {
        Difficulty difficulty = difficulty(mob, spot);
        return difficulty == null ? "" : difficulty;
    }

    @Override
    public Optional<Component> zone(Mob mob, Spot spot) {
        return Optional.ofNullable(difficulty(mob, spot)).filter(Difficulty::isValid).map(DungeonDifficultySource::name);
    }

    private static Component name(Difficulty difficulty) {
        return Component.translatableWithFallback(difficulty.typeTranslationKey(), Names.readable(difficulty.type().name) + " %s", difficulty.level());
    }

    @Override
    public List<Bonus> bonuses(Mob mob, Situation now) {
        PatternMatching.EntityData data = PatternMatching.EntityData.create(mob);
        PatternMatching.EntityScaleResult players = PerPlayerDifficulty.getAttributeModifiers(data, now.spot().level());
        Component count = Component.translatable("lexiscope.part.players", players.level() + 1);
        Bonus perPlayer = new Bonus("players", count, count, isRolled(players.modifiers()), one -> add(one, PLAYERS, players.modifiers(), players.level(), now.isHigh()));
        Difficulty difficulty = difficulty(mob, now.spot());
        if (difficulty == null || difficulty.entityLevel() == 0) return List.of(perPlayer);
        List<Config.AttributeModifier> place = attributes(difficulty.type().entities, data);
        return List.of(new Bonus("place", name(difficulty), Component.translatable("lexiscope.part.place"), isRolled(place), one -> add(one, PLACE, place, difficulty.entityLevel(), now.isHigh())), perPlayer);
    }

    private static List<Config.AttributeModifier> attributes(List<Config.EntityModifier> all, PatternMatching.EntityData mob) {
        return PatternMatching.getModifiersForEntity(all, mob).stream().flatMap(modifier -> modifier.attributes.stream()).toList();
    }

    private static boolean isRolled(List<Config.AttributeModifier> modifiers) {
        return modifiers.stream().anyMatch(modifier -> modifier.randomness > 0);
    }

    /** The mod rolls some of the bonuses. Here they get the smallest or the largest roll. */
    private void add(Mob mob, ResourceLocation id, List<Config.AttributeModifier> modifiers, int level, boolean isHigh) {
        List<Config.AttributeModifier> fixed = modifiers.stream().map(modifier -> {
            Config.AttributeModifier one = new Config.AttributeModifier(modifier.attribute, modifier.value);
            one.operation = modifier.operation;
            one.offset = modifier.offset + (isHigh ? modifier.randomness : -modifier.randomness);
            return one;
        }).toList();
        try {
            apply.invoke(null, new PatternMatching.EntityScaleResult(id.getPath(), fixed, level, 0), mob);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
        }
    }

    @Override
    public Optional<Crowd> crowd(Mob mob, Situation now) {
        Config.PerPlayerDifficulty rule = config().per_player_difficulty;
        if (rule == null || !rule.enabled || rule.entities == null || rule.counting == null) return Optional.empty();
        List<Config.AttributeModifier> modifiers = attributes(rule.entities, PatternMatching.EntityData.create(mob));
        if (modifiers.isEmpty()) return Optional.empty();
        int count = Math.max(1, rule.counting == Config.PerPlayerDifficulty.Counting.DIMENSION ? now.spot().level().players().size() : now.spot().level().getServer().getPlayerCount());
        return Optional.of(new Crowd(count, rule.cap, one -> {
            for (Config.AttributeModifier modifier : modifiers) Optional.ofNullable(modifier.attribute).map(ResourceLocation::tryParse).flatMap(BuiltInRegistries.ATTRIBUTE::getHolder)
                    .filter(attribute -> one.getAttributes().hasAttribute(attribute)).ifPresent(attribute -> one.getAttribute(attribute).removeModifier(PLAYERS));
            add(one, PLAYERS, modifiers, Math.min(count + 1, rule.cap) - 1, now.isHigh());
        }));
    }

    @Override
    public Optional<Predicate<ResourceLocation>> modifiers() {
        return Optional.of(id -> id.equals(PLACE) || id.equals(PLAYERS));
    }
}
