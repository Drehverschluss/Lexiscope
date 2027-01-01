package com.drehverschluss.lexiscope.codex;

import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.StepFiles;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * One line of the codex on the server.
 *
 * @param type for an entry that stands for several mobs the one that is shown
 * @param tier 1 to 6, 0 without one
 * @param kind also known for bosses
 * @param files what the data packs say about it
 * @param special only for an entry that stands for several mobs
 */
public record CodexMob(EntityType<?> type, FoundBy foundBy, int tier, boolean miniboss, MobKind kind, String modName, Optional<EntryFiles.Merged> files, Optional<Special> special) {
    /** In front of the name of the file. A mob never has such an id, so both can be kept side by side. */
    private static final String GROUP = "lexiscope_group/";

    /** @param number its place among the others */
    public record Special(int number, DropFiles.Named<GroupFiles.Group> file) {}

    public boolean isBoss() {
        return foundBy.boss;
    }

    public ResourceLocation id() {
        return special.map(one -> one.file.file().withPrefix(GROUP)).orElseGet(() -> BuiltInRegistries.ENTITY_TYPE.getKey(type));
    }

    /** As in packets. */
    public int key() {
        return special.map(one -> EntryKey.group(one.number)).orElseGet(() -> EntryKey.of(type));
    }

    /** How many kills show how much, see {@link Steps}. Empty for bosses. */
    public List<Integer> steps() {
        return isBoss() ? List.of() : special.map(one -> one.file.content().steps()).filter(steps -> !steps.isEmpty()).orElseGet(() -> StepFiles.of(kind));
    }
}
