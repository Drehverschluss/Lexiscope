package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.Range;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.Difficulty;

/**
 * How strong a mob is.
 *
 * @param attackKinds how it fights. With {@link AttackKind#MELEE} and another one, {@code attack} is only the damage up close
 * @param attack the attack damage before difficulty and armor, empty if the mob has none that is really used
 * @param level empty if no source knows levels
 * @param parts how the values come about, the own ones of the mob first. They add up to the values
 * @param sources names of the {@link StrengthSource}s that have added something
 * @param notes more about the values, see {@link StrengthSource#notes}
 * @param adjusted changed by what was seen at the last meeting, because something unknown makes this mob stronger
 */
public record Strength(Range health, Range armor, Range toughness, List<AttackKind> attackKinds, Optional<Range> attack, Optional<Range> level, Optional<PerPlayer> perPlayer, List<Part> parts,
        List<String> sources, List<StrengthSource.Note> notes, boolean adjusted) {
    private static final StreamCodec<ByteBuf, Optional<Range>> MAYBE = ByteBufCodecs.optional(Range.STREAM_CODEC);

    /**
     * What one source adds.
     *
     * @param attack 0 if the mob has no attack damage
     */
    public record Part(Component name, Range health, Range armor, Range toughness, Range attack) {
        static final StreamCodec<RegistryFriendlyByteBuf, Part> STREAM_CODEC = StreamCodec.composite(ComponentSerialization.TRUSTED_STREAM_CODEC, Part::name, Range.STREAM_CODEC, Part::health,
                Range.STREAM_CODEC, Part::armor, Range.STREAM_CODEC, Part::toughness, Range.STREAM_CODEC, Part::attack, Part::new);
    }

    /**
     * What every further player changes.
     *
     * @param players the values are for so many
     * @param health added health
     * @param attack added attack damage as a share of the one that is shown, 0.03 is 3 percent
     * @param mostPlayers players beyond this number change nothing
     */
    public record PerPlayer(int players, Range health, double attack, int mostPlayers) {
        static final StreamCodec<ByteBuf, PerPlayer> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, PerPlayer::players, Range.STREAM_CODEC, PerPlayer::health,
                ByteBufCodecs.DOUBLE, PerPlayer::attack, ByteBufCodecs.VAR_INT, PerPlayer::mostPlayers, PerPlayer::new);
    }

    private static final StreamCodec<ByteBuf, Optional<PerPlayer>> MAYBE_PER_PLAYER = ByteBufCodecs.optional(PerPlayer.STREAM_CODEC);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Part>> PARTS = Part.STREAM_CODEC.apply(ByteBufCodecs.list(64));
    private static final StreamCodec<ByteBuf, List<String>> NAMES = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<StrengthSource.Note>> NOTES = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, StrengthSource.Note::stat,
            ComponentSerialization.TRUSTED_STREAM_CODEC, StrengthSource.Note::text, StrengthSource.Note::new).apply(ByteBufCodecs.list(64));

    public static final StreamCodec<RegistryFriendlyByteBuf, Strength> STREAM_CODEC = StreamCodec.ofMember(Strength::write, Strength::read);

    /** For somebody who may not know yet what other players change. */
    public Strength withoutMorePlayers() {
        return new Strength(health, armor, toughness, attackKinds, attack, level, Optional.empty(), parts, sources, notes, adjusted);
    }

    private void write(RegistryFriendlyByteBuf to) {
        Range.STREAM_CODEC.encode(to, health);
        Range.STREAM_CODEC.encode(to, armor);
        Range.STREAM_CODEC.encode(to, toughness);
        AttackKind.STREAM_CODEC.encode(to, attackKinds);
        MAYBE.encode(to, attack);
        MAYBE.encode(to, level);
        MAYBE_PER_PLAYER.encode(to, perPlayer);
        PARTS.encode(to, parts);
        NAMES.encode(to, sources);
        NOTES.encode(to, notes);
        to.writeBoolean(adjusted);
    }

    private static Strength read(RegistryFriendlyByteBuf from) {
        return new Strength(Range.STREAM_CODEC.decode(from), Range.STREAM_CODEC.decode(from), Range.STREAM_CODEC.decode(from), AttackKind.STREAM_CODEC.decode(from),
                MAYBE.decode(from), MAYBE.decode(from), MAYBE_PER_PLAYER.decode(from), PARTS.decode(from), NAMES.decode(from), NOTES.decode(from), from.readBoolean());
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
