package com.drehverschluss.lexiscope.codex;

import com.drehverschluss.lexiscope.data.EntryFiles;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * One line of the codex on the server.
 *
 * @param tier 1 to 6, 0 without one
 * @param kind also known for bosses
 * @param files what the data packs say about it
 */
public record CodexMob(EntityType<?> type, FoundBy foundBy, int tier, boolean miniboss, MobKind kind, String modName, Optional<EntryFiles.Merged> files) {
    public boolean isBoss() {
        return foundBy.boss;
    }

    public ResourceLocation id() {
        return BuiltInRegistries.ENTITY_TYPE.getKey(type);
    }
}
