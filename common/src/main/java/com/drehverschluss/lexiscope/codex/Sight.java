package com.drehverschluss.lexiscope.codex;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What one player may see of an entry. Whatever is missing here never leaves the server. @param bits one for each {@link Part} */
public record Sight(int bits) {
    public enum Part {
        /** The entry itself: name, picture, mod and place. Without it the list only has "????????" for it. */
        NAME,
        STRENGTH, MORE_PLAYERS, FIGHT, OWN_DROPS, COMMON_ROWS, RARE_ROWS,
        /** The chances and amounts of the drops. Without it they are there, but not how often they come. */
        CHANCES
    }

    public static final Sight NOTHING = new Sight(0), ALL = new Sight((1 << Part.values().length) - 1);
    public static final StreamCodec<ByteBuf, Sight> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Sight::new, Sight::bits);

    public static Sight of(Part... parts) {
        int bits = 0;
        for (Part part : parts) bits |= 1 << part.ordinal();
        return new Sight(bits);
    }

    public boolean has(Part part) {
        return (bits & 1 << part.ordinal()) != 0;
    }

    /** @param row {@link Steps#COMMON_ROWS} or {@link Steps#RARE_ROWS} */
    public boolean hasRow(int row) {
        return has(row == Steps.RARE_ROWS ? Part.RARE_ROWS : Part.COMMON_ROWS);
    }

    public Sight with(Sight other) {
        return new Sight(bits | other.bits);
    }

    /** Is there anything here that the other one does not have. */
    public boolean isMoreThan(Sight other) {
        return (bits & ~other.bits) != 0;
    }

    /** A normal mob after so many kills. Its name, place and how to fight it are always there. */
    public static Sight afterKills(List<Integer> steps, int kills) {
        Sight sight = of(Part.NAME, Part.FIGHT, Part.CHANCES);
        int open = Steps.open(steps, kills);
        if (open >= Steps.STRENGTH) sight = sight.with(of(Part.STRENGTH, Part.MORE_PLAYERS));
        if (open >= Steps.OWN_DROPS) sight = sight.with(of(Part.OWN_DROPS));
        if (open >= Steps.COMMON_ROWS) sight = sight.with(of(Part.COMMON_ROWS));
        return open >= Steps.RARE_ROWS ? sight.with(of(Part.RARE_ROWS)) : sight;
    }
}
