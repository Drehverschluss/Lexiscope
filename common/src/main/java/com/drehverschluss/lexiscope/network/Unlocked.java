package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.EntryKey;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the player has just unlocked something. At most one in a second, however much it was. @param entry as in {@link EntryKey} @param more so many others besides it */
public record Unlocked(int entry, int more) implements CustomPacketPayload {
    public static final Type<Unlocked> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "unlocked"));
    public static final StreamCodec<ByteBuf, Unlocked> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Unlocked::entry, ByteBufCodecs.VAR_INT, Unlocked::more, Unlocked::new);

    @Override
    public Type<Unlocked> type() {
        return TYPE;
    }
}
