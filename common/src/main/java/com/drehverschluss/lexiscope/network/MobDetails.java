package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.strength.Strength;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client, the answer to a {@link MobRequest}.
 *
 * @param strength for a normal mob at the place of the player, empty if the mob can't be read
 */
public record MobDetails(int mob, Optional<Strength> strength) implements CustomPacketPayload {
    public static final Type<MobDetails> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "details"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MobDetails> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MobDetails::mob, ByteBufCodecs.optional(Strength.STREAM_CODEC), MobDetails::strength, MobDetails::new);

    @Override
    public Type<MobDetails> type() {
        return TYPE;
    }
}
