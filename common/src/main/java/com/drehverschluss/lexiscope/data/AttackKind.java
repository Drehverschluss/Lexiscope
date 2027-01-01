package com.drehverschluss.lexiscope.data;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** How a mob hurts others. Some do both: a blaze hits whoever comes close and throws fireballs at everybody else. */
public enum AttackKind implements StringRepresentable {
    MELEE, RANGED, EXPLOSION, MAGIC, NONE;

    public static final Codec<AttackKind> CODEC = StringRepresentable.fromEnum(AttackKind::values);
    /** In files {@code "ranged"} or {@code ["melee", "ranged"]}. */
    public static final Codec<List<AttackKind>> LIST_CODEC = Codec.either(CODEC, CODEC.listOf(1, 4))
            .xmap(either -> either.map(List::of, kinds -> kinds), kinds -> kinds.size() == 1 ? Either.left(kinds.getFirst()) : Either.right(kinds));
    public static final StreamCodec<ByteBuf, List<AttackKind>> STREAM_CODEC = ByteBufCodecs.<ByteBuf, AttackKind>list(8)
            .apply(ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], AttackKind::ordinal));

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
