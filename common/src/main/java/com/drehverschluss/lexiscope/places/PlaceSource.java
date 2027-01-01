package com.drehverschluss.lexiscope.places;

import com.drehverschluss.lexiscope.data.MobEntry;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** Knows places of mobs. Runs on the server thread, so it has to be quick: anything slow has to be done before, see {@link TemplateSearch}. */
public interface PlaceSource {
    PlaceOrigin origin();

    /** @param out takes a mob and one of its places. An empty place (null) means: this mob is nowhere, and that is known for sure. */
    void collect(MinecraftServer server, BiConsumer<ResourceLocation, MobEntry.Place> out);
}
