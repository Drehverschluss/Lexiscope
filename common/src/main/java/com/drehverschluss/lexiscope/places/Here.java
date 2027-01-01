package com.drehverschluss.lexiscope.places;

import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.learn.Encounters;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;

/**
 * The place a player asks for.
 *
 * @param mobLevel the levels of the mob here, empty if no source knows levels
 * @param worldTier empty if no source knows one
 */
public record Here(ServerLevel level, BlockPos place, Optional<Range> mobLevel, Optional<Integer> worldTier) {
    public static Here of(ServerPlayer player, EntityType<?> mob) {
        return new Here(player.serverLevel(), player.blockPosition(), StrengthSources.levels(mob, player.serverLevel(), player.blockPosition()), StrengthSources.worldTier(player));
    }

    /** What the screen says about it. */
    public record View(ResourceLocation dimension, Optional<ResourceLocation> biome, Optional<ResourceLocation> structure, Optional<Range> mobLevel, Optional<Integer> worldTier) {
        public static final StreamCodec<FriendlyByteBuf, View> STREAM_CODEC = StreamCodec.of((to, view) -> {
            to.writeResourceLocation(view.dimension);
            to.writeOptional(view.biome, (out, id) -> out.writeResourceLocation(id));
            to.writeOptional(view.structure, (out, id) -> out.writeResourceLocation(id));
            to.writeOptional(view.mobLevel, (out, range) -> Range.STREAM_CODEC.encode(out, range));
            to.writeOptional(view.worldTier, FriendlyByteBuf::writeVarInt);
        }, from -> new View(from.readResourceLocation(), from.readOptional(in -> in.readResourceLocation()), from.readOptional(in -> in.readResourceLocation()),
                from.readOptional(in -> Range.STREAM_CODEC.decode(in)), from.readOptional(FriendlyByteBuf::readVarInt)));
    }

    public View view() {
        return new View(level.dimension().location(), level.getBiome(place).unwrapKey().map(key -> key.location()), Encounters.structureAt(level, place).flatMap(Place::id), mobLevel, worldTier);
    }
}
