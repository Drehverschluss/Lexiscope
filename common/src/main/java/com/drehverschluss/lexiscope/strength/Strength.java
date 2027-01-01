package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.Range;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.Difficulty;

/**
 * How strong a mob is.
 *
 * @param attackKinds how it fights. With {@link AttackKind#MELEE} and another one, {@code attack} is only the damage up close
 * @param attack the attack damage before difficulty and armor, empty if the mob has none that is really used
 * @param level empty if no source knows levels
 * @param sources names of the {@link StrengthSource}s that were asked
 * @param adjusted changed by what was seen at the last meeting, because something unknown makes this mob stronger
 */
public record Strength(Range health, Range armor, Range toughness, List<AttackKind> attackKinds, Optional<Range> attack, Optional<Range> level,
        Optional<StrengthSource.PerPlayer> perPlayer, List<String> sources, boolean adjusted) {
    private static final StreamCodec<ByteBuf, StrengthSource.PerPlayer> PER_PLAYER = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, StrengthSource.PerPlayer::health, ByteBufCodecs.DOUBLE, StrengthSource.PerPlayer::attack,
            ByteBufCodecs.VAR_INT, StrengthSource.PerPlayer::mostPlayers, StrengthSource.PerPlayer::new);
    private static final StreamCodec<ByteBuf, Optional<Range>> MAYBE = ByteBufCodecs.optional(Range.STREAM_CODEC);
    private static final StreamCodec<ByteBuf, Optional<StrengthSource.PerPlayer>> MAYBE_PER_PLAYER = ByteBufCodecs.optional(PER_PLAYER);
    private static final StreamCodec<ByteBuf, List<String>> NAMES = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64));

    public static final StreamCodec<FriendlyByteBuf, Strength> STREAM_CODEC = StreamCodec.ofMember(Strength::write, Strength::read);

    private void write(FriendlyByteBuf to) {
        Range.STREAM_CODEC.encode(to, health);
        Range.STREAM_CODEC.encode(to, armor);
        Range.STREAM_CODEC.encode(to, toughness);
        AttackKind.STREAM_CODEC.encode(to, attackKinds);
        MAYBE.encode(to, attack);
        MAYBE.encode(to, level);
        MAYBE_PER_PLAYER.encode(to, perPlayer);
        NAMES.encode(to, sources);
        to.writeBoolean(adjusted);
    }

    private static Strength read(FriendlyByteBuf from) {
        return new Strength(Range.STREAM_CODEC.decode(from), Range.STREAM_CODEC.decode(from), Range.STREAM_CODEC.decode(from), AttackKind.STREAM_CODEC.decode(from),
                MAYBE.decode(from), MAYBE.decode(from), MAYBE_PER_PLAYER.decode(from), NAMES.decode(from), from.readBoolean());
    }

    /** The damage a player without armor takes, the same rule as in {@code Player.hurt}. Peaceful shows the normal damage, there are no hostile mobs to ask. */
    public Optional<Range> attackOnPlayers(Difficulty difficulty) {
        return attack.map(range -> switch (difficulty) {
            case EASY -> range.map(damage -> Math.min(damage / 2 + 1, damage));
            case HARD -> range.map(damage -> damage * 1.5);
            case NORMAL, PEACEFUL -> range;
        });
    }
}
