package com.drehverschluss.lexiscope.drops;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Why something does not drop in a usual kill at this place.
 *
 * @param what ids, tags with a # in front, or the words of a file. Empty if there is nothing to name
 */
public record Why(Kind kind, List<String> what) {
    public enum Kind {
        /** Only in one of these dimensions, biomes or structures. */
        DIMENSION(true), BIOME(true), STRUCTURE(true),
        /** Somewhere else, without a name for it. */
        PLACE(true),
        /** From this level of the mob on. */
        LEVEL(true),
        /** A file says it in its own words. */
        WORDS(true),
        /** Only if one of these mobs kills it. */
        KILLER(false),
        LIGHTNING(false),
        /** Only from the one that leads a patrol or a raid. */
        CAPTAIN(false),
        /** Something nobody has words for. */
        CONDITIONS(false);

        /** It drops, only not here. */
        public final boolean isPlace;

        Kind(boolean isPlace) {
            this.isPlace = isPlace;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    static final Why PLACE = new Why(Kind.PLACE, List.of()), CONDITIONS = new Why(Kind.CONDITIONS, List.of()), CAPTAIN = new Why(Kind.CAPTAIN, List.of());

    public static final StreamCodec<FriendlyByteBuf, Why> STREAM_CODEC = StreamCodec.of((to, why) -> {
        to.writeByte(why.kind.ordinal());
        to.writeCollection(why.what, FriendlyByteBuf::writeUtf);
    }, from -> new Why(Kind.values()[Math.floorMod(from.readByte(), Kind.values().length)], from.readList(FriendlyByteBuf::readUtf)));

    /** One of both is enough. */
    Why or(Why other) {
        if (kind != other.kind) return kind.isPlace && other.kind.isPlace ? PLACE : CONDITIONS;
        List<String> both = new ArrayList<>(what);
        other.what.stream().filter(one -> !both.contains(one)).forEach(both::add);
        return new Why(kind, List.copyOf(both));
    }
}
