package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.places.PlaceOrigin;
import com.drehverschluss.lexiscope.progress.MobProgress;
import com.drehverschluss.lexiscope.scan.ScannerMod;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import io.netty.buffer.ByteBuf;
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
 * @param here only if the strength depends on it
 * @param extras for an entry that stands for several mobs: what all of them have more than a normal mob
 * @param progress of the player who asks
 * @param sight what this player has unlocked. The strength is missing without its part
 * @param hidesMorePlayers more players would change something, but the player has not unlocked what
 * @param finds every structure of this mob the player has discovered. Empty without a map, or if the mob has no structure
 */
public record MobDetails(int mob, Optional<Strength> strength, Optional<Here.View> here, List<StrengthSource.Extra> extras, Places places, MobProgress.View progress, Sight sight, boolean hidesMorePlayers,
                         Optional<List<ScannerMod.Find>> finds) implements CustomPacketPayload {
    public static final Type<MobDetails> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "details"));
    private static final StreamCodec<ByteBuf, StrengthSource.Extra> EXTRA = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, StrengthSource.Extra::stat, ByteBufCodecs.BOOL, StrengthSource.Extra::isShare,
            Range.STREAM_CODEC, StrengthSource.Extra::amount, StrengthSource.Extra::new);
    public static final StreamCodec<RegistryFriendlyByteBuf, MobDetails> STREAM_CODEC = StreamCodec.ofMember(MobDetails::write, MobDetails::read);

    private void write(RegistryFriendlyByteBuf to) {
        to.writeVarInt(mob);
        to.writeOptional(strength, (out, one) -> Strength.STREAM_CODEC.encode(to, one));
        to.writeOptional(here, (out, one) -> Here.View.STREAM_CODEC.encode(to, one));
        to.writeCollection(extras, EXTRA);
        Places.STREAM_CODEC.encode(to, places);
        MobProgress.View.STREAM_CODEC.encode(to, progress);
        Sight.STREAM_CODEC.encode(to, sight);
        to.writeBoolean(hidesMorePlayers);
        to.writeOptional(finds, (out, all) -> out.writeCollection(all, ScannerMod.Find.STREAM_CODEC));
    }

    private static MobDetails read(RegistryFriendlyByteBuf from) {
        return new MobDetails(from.readVarInt(), from.readOptional(in -> Strength.STREAM_CODEC.decode(from)), from.readOptional(in -> Here.View.STREAM_CODEC.decode(from)), from.readList(EXTRA),
                Places.STREAM_CODEC.decode(from), MobProgress.View.STREAM_CODEC.decode(from), Sight.STREAM_CODEC.decode(from), from.readBoolean(),
                from.readOptional(in -> List.copyOf(in.readList(ScannerMod.Find.STREAM_CODEC))));
    }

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
