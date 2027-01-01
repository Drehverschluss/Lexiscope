package com.drehverschluss.lexiscope.data;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** How a mob hurts others. Only {@link #MELEE} uses the attack damage attribute for sure, see StrengthCalculator. */
public enum AttackKind implements StringRepresentable {
    MELEE, RANGED, EXPLOSION, MAGIC, NONE;

    public static final Codec<AttackKind> CODEC = StringRepresentable.fromEnum(AttackKind::values);
    public static final StreamCodec<ByteBuf, AttackKind> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], AttackKind::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
