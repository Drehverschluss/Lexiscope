package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** Client to server: tell me more about this mob. Just a number, so that a wrong one can be refused without closing the connection. */
public record MobRequest(int mob) implements CustomPacketPayload {
    public static final Type<MobRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "request"));
    public static final StreamCodec<ByteBuf, MobRequest> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(MobRequest::new, MobRequest::mob);

    public static MobRequest of(EntityType<?> type) {
        return new MobRequest(BuiltInRegistries.ENTITY_TYPE.getId(type));
    }

    @Override
    public Type<MobRequest> type() {
        return TYPE;
    }
}
