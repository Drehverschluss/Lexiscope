package com.drehverschluss.lexiscope.scan;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** A mod with a map of discovered structures and with scanners for structures and for danger, as Journeyscope has. Asked through {@link Scanners}, on the server thread only. */
public interface ScannerMod {
    int HIGHEST = 4;

    /** The best scanners a player has ever used on a kind of structure, 0 without one. */
    record Tiers(int structure, int danger) {
        public static final Tiers NONE = new Tiers(0, 0);
    }

    /** A structure a player has discovered. @param done the player has marked it as done */
    record Find(ResourceLocation structure, ResourceLocation dimension, BlockPos pos, boolean done) {
        public static final StreamCodec<FriendlyByteBuf, Find> STREAM_CODEC = StreamCodec.of((to, find) -> {
            to.writeResourceLocation(find.structure);
            to.writeResourceLocation(find.dimension);
            to.writeBlockPos(find.pos);
            to.writeBoolean(find.done);
        }, from -> new Find(from.readResourceLocation(), from.readResourceLocation(), from.readBlockPos(), from.readBoolean()));
    }

    /** Hears of news about scanners. */
    interface Listener {
        /** A player has used a better scanner on a structure, or has just discovered it. */
        void raised(ServerPlayer player);

        /** Everything a player had discovered was deleted. */
        void reset(ServerPlayer player);
    }

    /** Are the scanners turned on, and not only the map. */
    boolean isActive();

    /** Every structure the player has discovered. */
    Map<ResourceLocation, Tiers> tiers(ServerPlayer player);

    /** The tier of the danger scanner the player uses right now if it reaches this place, otherwise 0. */
    int dangerTierAt(ServerPlayer player, BlockPos pos);

    /** The tier of the danger scanner the player uses right now, 0 without one and while the scanners are turned off. It may still reach nothing where the player is. */
    int dangerTier(ServerPlayer player);

    /** The lowest tier of a danger scanner that works below ground and in the Nether, 0 if none does. Can change at any time. */
    int undergroundDangerTier();

    /** Structures of this kind can be scanned, but nobody ever gets to see where they are. Can change at any time. */
    boolean isHidden(ResourceLocation structure);

    /** Every structure of this kind the player has discovered, in all dimensions. */
    List<Find> finds(ServerPlayer player, ResourceLocation structure);
}
