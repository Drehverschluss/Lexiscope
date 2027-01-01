package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * Client to server: what does this mob drop. Just numbers, so that wrong ones can be refused without closing the connection.
 *
 * @param index which line or row, 0 for everything else
 */
public record DropsRequest(int mob, int what, int index) implements CustomPacketPayload {
    /** The lines and rows, the items of one row, what can be made of one line, and the loot tables behind all of it (only for operators and in creative mode). */
    public enum What { DROPS, ROW, MADE, TABLES }

    public static final Type<DropsRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "drops_request"));
    public static final StreamCodec<ByteBuf, DropsRequest> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, DropsRequest::mob, ByteBufCodecs.VAR_INT, DropsRequest::what,
            ByteBufCodecs.VAR_INT, DropsRequest::index, DropsRequest::new);

    public static DropsRequest of(EntityType<?> type, What what, int index) {
        return new DropsRequest(BuiltInRegistries.ENTITY_TYPE.getId(type), what.ordinal(), index);
    }

    @Override
    public Type<DropsRequest> type() {
        return TYPE;
    }
}
