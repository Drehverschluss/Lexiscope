package com.drehverschluss.lexiscope.places;

import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.learn.Encounters;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;

/**
 * The place a player asks for.
 *
 * @param zone what makes the place harder than others, like "Dungeon 5"
 * @param mobLevel the levels of the mob here, empty if no source knows levels
 * @param worldTier empty if no source knows one
 */
public record Here(ServerLevel level, BlockPos place, Optional<Component> zone, Optional<Range> mobLevel, Optional<Integer> worldTier) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Component>> TEXT = ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC;

    public static Here of(ServerPlayer player, EntityType<?> mob) {
        StrengthSources.About about = StrengthSources.about(mob, Spot.at(player.serverLevel(), player.blockPosition()), player);
        return new Here(player.serverLevel(), player.blockPosition(), about.zone(), about.levels(), StrengthSources.worldTier(player));
    }

    /** What the screen says about it. */
    public record View(ResourceLocation dimension, Optional<ResourceLocation> biome, Optional<ResourceLocation> structure, Optional<Component> zone, Optional<Range> mobLevel, Optional<Component> worldTier) {
        public static final StreamCodec<RegistryFriendlyByteBuf, View> STREAM_CODEC = StreamCodec.of((to, view) -> {
            to.writeResourceLocation(view.dimension);
            to.writeOptional(view.biome, (out, id) -> out.writeResourceLocation(id));
            to.writeOptional(view.structure, (out, id) -> out.writeResourceLocation(id));
            TEXT.encode(to, view.zone);
            to.writeOptional(view.mobLevel, (out, range) -> Range.STREAM_CODEC.encode(out, range));
            TEXT.encode(to, view.worldTier);
        }, from -> new View(from.readResourceLocation(), from.readOptional(in -> in.readResourceLocation()), from.readOptional(in -> in.readResourceLocation()),
                TEXT.decode(from), from.readOptional(in -> Range.STREAM_CODEC.decode(in)), TEXT.decode(from)));
    }

    public View view() {
        return new View(level.dimension().location(), level.getBiome(place).unwrapKey().map(key -> key.location()), Encounters.structureAt(level, place).flatMap(Place::id), zone, mobLevel,
                worldTier.map(tier -> StrengthSources.worldTierName(tier).orElseGet(() -> Component.literal(String.valueOf(tier)))));
    }
}
