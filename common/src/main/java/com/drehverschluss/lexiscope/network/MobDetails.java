package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.places.PlaceOrigin;
import com.drehverschluss.lexiscope.progress.MobProgress;
import com.drehverschluss.lexiscope.strength.Strength;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client, the answer to a {@link MobRequest}.
 *
 * @param strength for a normal mob at the place of the player, empty if the mob can't be read
 * @param progress of the player who asks
 * @param open how many parts this player has unlocked, see {@link Steps}. The strength is missing if it is none
 */
public record MobDetails(int mob, Optional<Strength> strength, Places places, MobProgress.View progress, int open) implements CustomPacketPayload {
    public static final Type<MobDetails> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "details"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MobDetails> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MobDetails::mob,
            ByteBufCodecs.optional(Strength.STREAM_CODEC), MobDetails::strength, Places.STREAM_CODEC, MobDetails::places, MobProgress.View.STREAM_CODEC, MobDetails::progress, ByteBufCodecs.VAR_INT, MobDetails::open, MobDetails::new);

    /**
     * @param origin empty if nobody knows a place
     * @param list empty although there is an origin: the mob never appears by itself. At most {@link #MOST}
     * @param more so many places are left out
     * @param searching the server is still looking, ask again later
     */
    public record Places(Optional<PlaceOrigin> origin, List<Place> list, int more, boolean searching) {
        /** In a large modpack a mob can be in a hundred biomes. */
        private static final int MOST = 32;
        private static final StreamCodec<FriendlyByteBuf, Places> STREAM_CODEC = StreamCodec.ofMember(Places::write, Places::read);

        public static Places of(Optional<PlaceIndex.Known> known, boolean searching) {
            List<Place> all = known.map(PlaceIndex.Known::places).orElse(List.of());
            return new Places(known.map(PlaceIndex.Known::origin), all.size() > MOST ? all.subList(0, MOST) : all, Math.max(0, all.size() - MOST), searching);
        }

        private void write(FriendlyByteBuf to) {
            to.writeByte(origin.map(Enum::ordinal).orElse(-1));
            to.writeCollection(list, (out, place) -> {
                out.writeByte(place.type().ordinal());
                out.writeOptional(place.id(), (o, id) -> o.writeResourceLocation(id));
                out.writeOptional(place.dimension(), (o, id) -> o.writeResourceLocation(id));
            });
            to.writeVarInt(more);
            to.writeBoolean(searching);
        }

        private static Places read(FriendlyByteBuf from) {
            int origin = from.readByte();
            return new Places(origin < 0 || origin >= PlaceOrigin.values().length ? Optional.empty() : Optional.of(PlaceOrigin.values()[origin]), from.readList(in ->
                    new Place(Place.Kind.values()[Math.floorMod(in.readByte(), Place.Kind.values().length)], in.readOptional(i -> i.readResourceLocation()), in.readOptional(i -> i.readResourceLocation()))),
                    from.readVarInt(), from.readBoolean());
        }
    }

    @Override
    public Type<MobDetails> type() {
        return TYPE;
    }
}
