package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.EntryKey;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * Client to server: tell me more about this mob. Just a number, so that a wrong one can be refused without closing the connection.
 *
 * @param mob as in {@link EntryKey}
 * @param all also what the player has not unlocked yet. Only for operators, for the view of loot tables
 */
public record MobRequest(int mob, boolean all) implements CustomPacketPayload {
    public static final Type<MobRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "request"));
    public static final StreamCodec<ByteBuf, MobRequest> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MobRequest::mob, ByteBufCodecs.BOOL, MobRequest::all, MobRequest::new);

    public static MobRequest of(EntityType<?> type) {
        return new MobRequest(EntryKey.of(type), false);
    }

    @Override
    public Type<MobRequest> type() {
        return TYPE;
    }
}
