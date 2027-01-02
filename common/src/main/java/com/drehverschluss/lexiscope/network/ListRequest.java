package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: the view of loot tables was opened or closed. A new {@link CodexList} only comes back if it is another one. @param all also bosses the player has not unlocked. Only for operators */
public record ListRequest(boolean all) implements CustomPacketPayload {
    public static final Type<ListRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "list_request"));
    public static final StreamCodec<ByteBuf, ListRequest> STREAM_CODEC = ByteBufCodecs.BOOL.map(ListRequest::new, ListRequest::all);

    @Override
    public Type<ListRequest> type() {
        return TYPE;
    }
}
