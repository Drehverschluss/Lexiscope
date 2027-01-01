package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.places.Spot;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * Something that makes mobs stronger than their own numbers, for example a difficulty mod. Lexiscope never changes real mobs: a source works on a mob that only
 * exists in memory. Runs on the server thread. If a source throws an error it is switched off, everything else goes on.
 */
public interface StrengthSource {
    /** Shown where values come from. */
    String name();

    /**
     * Changes whenever this source starts to calculate in another way: another version of its mod, other settings. Then everything learned from meetings is learned
     * again. Asked every second and compared with the last start of the world, so it has to be quick and always the same text for the same settings.
     */
    default String state() {
        return name();
    }

    /** The levels this mob can have at a place, empty if it has none or this source knows no levels. */
    default Optional<Range> levels(Mob mob, Spot spot, @Nullable ServerPlayer player) {
        return Optional.empty();
    }

    /** The World Tier of a player or something like it, empty if this source knows none. Some loot depends on it. */
    default OptionalInt worldTier(ServerPlayer player) {
        return OptionalInt.empty();
    }

    /** What a World Tier is called, without one the number is shown. */
    default Optional<Component> worldTierName(int tier) {
        return Optional.empty();
    }

    /** What makes this place harder than others, like "Dungeon 5". */
    default Optional<Component> zone(Mob mob, Spot spot) {
        return Optional.empty();
    }

    /** How good loot is at this place, like the level of a dungeon. Empty if this source does not know or it is nothing special. */
    default OptionalInt lootLevel(Mob mob, Spot spot) {
        return OptionalInt.empty();
    }

    /** Gives a mob in memory one of the levels of {@link #levels}, as if it had appeared with it. */
    default void setLevel(Mob mob, int level) {}

    /** Two places with equal answers also give equal values, so only one of them is calculated. */
    default Object sameAs(Mob mob, Spot spot) {
        return "";
    }

    /** Everything this source adds to the mob right now, in this order. */
    List<Bonus> bonuses(Mob mob, Situation now);

    /** A hit of this mob as a player feels it, for bonuses that are no part of the attack damage of the mob. */
    default double hit(Mob mob, double damage) {
        return damage;
    }

    /** More about the values that is no number of its own, like "takes less damage by magic". Called when the bonuses of this source are on the mob. */
    default List<Note> notes(Mob mob, Situation now) {
        return List.of();
    }

    /** What the next player would change, empty if nothing. Called when all bonuses are on the mob. */
    default Optional<Crowd> crowd(Mob mob, Situation now) {
        return Optional.empty();
    }

    /**
     * Recognizes what this source has put on a real mob. Without it, Lexiscope can only compare a real mob with the calculation for the same place, and that goes wrong
     * if something has changed since the mob appeared.
     */
    default Optional<Predicate<ResourceLocation>> modifiers() {
        return Optional.empty();
    }

    /** For an entry that stands for several mobs: what the ones with this marker have more than a normal mob. */
    default List<Extra> extras(String marker, ServerPlayer player) {
        return List.of();
    }

    /**
     * @param levels all levels the mob can have at this place
     * @param level one of them, 0 without levels
     * @param isHigh the values are calculated twice, once as low and once as high as possible
     * @param player who is asking, null for values that are the same for everybody
     */
    record Situation(CodexMob entry, Spot spot, Optional<Range> levels, int level, boolean isHigh, @Nullable ServerPlayer player) {}

    /**
     * @param key always the same for the same kind of bonus
     * @param name what stands in front of the number, like "Level 100"
     * @param general the name if it differs from place to place
     * @param varies it is rolled, so it depends on {@link Situation#isHigh}
     * @param add puts it on the mob, usually as attribute modifiers
     */
    record Bonus(String key, Component name, Component general, boolean varies, Consumer<Mob> add) {}

    /** @param stat the value it is about, as in {@link Extra} */
    record Note(String stat, Component text) {}

    /**
     * @param players that count now
     * @param mostPlayers players beyond this number change nothing
     * @param oneMore changes the mob to what it would be with one more player
     */
    record Crowd(int players, int mostPlayers, Consumer<Mob> oneMore) {}

    /**
     * @param stat {@code health}, {@code armor}, {@code toughness} or {@code attack}
     * @param isShare 0.5 is 50 percent more
     * @param amount from the weakest to the strongest of them
     */
    record Extra(String stat, boolean isShare, Range amount) {}
}
