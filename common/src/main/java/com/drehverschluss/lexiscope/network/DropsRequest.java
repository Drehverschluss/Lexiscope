package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.EntryKey;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: what does this mob drop. Just numbers, so that wrong ones can be refused without closing the connection.
 *
 * @param mob as in {@link EntryKey}
 * @param index which line or row, 0 for everything else
 * @param all also what the player has not unlocked yet. Only for operators, for the view of loot tables
 */
public record DropsRequest(int mob, int what, int index, boolean all) implements CustomPacketPayload {
    /** The lines and rows, the items of one row, what can be made of one line, and the loot tables behind all of it (only for operators and in creative mode). */
    public enum What { DROPS, ROW, MADE, TABLES }

    public static final Type<DropsRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "drops_request"));
    public static final StreamCodec<ByteBuf, DropsRequest> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, DropsRequest::mob, ByteBufCodecs.VAR_INT, DropsRequest::what,
            ByteBufCodecs.VAR_INT, DropsRequest::index, ByteBufCodecs.BOOL, DropsRequest::all, DropsRequest::new);

    @Override
    public Type<DropsRequest> type() {
        return TYPE;
    }
}
