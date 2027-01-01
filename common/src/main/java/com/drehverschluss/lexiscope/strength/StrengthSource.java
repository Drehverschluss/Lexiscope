package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.data.Range;
import java.util.Optional;
import java.util.OptionalInt;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Something that makes mobs stronger than their own numbers, for example a difficulty mod. Lexiscope never changes real mobs: a source works on a mob that only
 * exists in memory. Runs on the server thread. If a source throws an error it is switched off, everything else goes on.
 */
public interface StrengthSource {
    /** Shown where values come from. */
    String name();

    /** The levels this kind of mob can have at a place, empty if this source knows no levels. */
    default Optional<Range> levels(EntityType<?> type, ServerLevel level, BlockPos place) {
        return Optional.empty();
    }

    /** The World Tier of a player or something like it, empty if this source knows none. Some loot depends on it. */
    default OptionalInt worldTier(ServerPlayer player) {
        return OptionalInt.empty();
    }

    /**
     * Puts the bonuses on the mob, usually as attribute modifiers.
     *
     * @param mobLevel one of {@link #levels}, or 0 if no source knows a level
     * @param player who is asking, null for values that are the same for everybody
     */
    void apply(Mob mob, int mobLevel, ServerLevel level, BlockPos place, @Nullable ServerPlayer player);

    /** What every further player changes, empty if nothing. */
    default Optional<PerPlayer> perExtraPlayer(EntityType<?> type) {
        return Optional.empty();
    }

    /**
     * @param health added health
     * @param attack added attack damage as a share, 0.03 is 3 percent
     * @param mostPlayers players beyond this number change nothing
     */
    record PerPlayer(double health, double attack, int mostPlayers) {}
}
