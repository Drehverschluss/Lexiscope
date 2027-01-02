package com.drehverschluss.lexiscope.codex;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;

/** The number packets use for an entry of the codex: the one of its entity type, or a much larger one for an entry that stands for several mobs. */
public final class EntryKey {
    /** No game has so many kinds of mobs. */
    private static final int FIRST_GROUP = 1 << 24, FIRST_HIDDEN = 1 << 25;

    private EntryKey() {}

    public static int of(EntityType<?> type) {
        return BuiltInRegistries.ENTITY_TYPE.getId(type);
    }

    /** Only for the screen: a boss the player has not found yet has no number the server would understand. @param number its place among the hidden ones */
    public static int hidden(int number) {
        return FIRST_HIDDEN + number;
    }

    /** @param number its place in the list */
    public static int group(int number) {
        return FIRST_GROUP + number;
    }
}
