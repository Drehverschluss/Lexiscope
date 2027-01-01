package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: how often this player has defeated which mobs, everything when joining and later only what has changed. The keys are the numbers of the entity types. */
public record KillCounts(Map<Integer, Integer> kills) implements CustomPacketPayload {
    public static final Type<KillCounts> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "kills"));
    public static final StreamCodec<ByteBuf, KillCounts> STREAM_CODEC = ByteBufCodecs.<ByteBuf, Integer, Integer, Map<Integer, Integer>>map(HashMap::new, ByteBufCodecs.VAR_INT, ByteBufCodecs.VAR_INT)
            .map(KillCounts::new, KillCounts::kills);

    @Override
    public Type<KillCounts> type() {
        return TYPE;
    }
}
