package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: what is in this loot table. Only answered for operators and in creative mode.
 *
 * @param mob whose death the chances are for
 * @param table a text, so that a wrong one can be refused without closing the connection
 */
public record TableRequest(int mob, String table) implements CustomPacketPayload {
    public static final Type<TableRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "table_request"));
    public static final StreamCodec<FriendlyByteBuf, TableRequest> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TableRequest::mob, ByteBufCodecs.STRING_UTF8, TableRequest::table, TableRequest::new);

    @Override
    public Type<TableRequest> type() {
        return TYPE;
    }
}
