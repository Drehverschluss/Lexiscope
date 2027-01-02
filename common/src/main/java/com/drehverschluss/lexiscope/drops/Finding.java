package com.drehverschluss.lexiscope.drops;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * Something {@code /lexiscope check} has found.
 *
 * @param mob empty if it does not belong to a single mob
 * @param what the id it is about
 * @param hint what was probably meant, or the reason. Can be empty
 * @param where the file or table that says so. Can be empty
 * @param accepted the file of the mob says that it is meant to be so
 */
public record Finding(Optional<ResourceLocation> mob, Kind kind, String what, String hint, String where, boolean accepted) {
    public enum Kind {
        /** A table is named somewhere, but does not exist. */
        MISSING_TABLE,
        /** The game could not read the file of a table, mostly because of an item that does not exist. */
        BROKEN_TABLE,
        EMPTY_TABLE,
        MISSING_TAG,
        EMPTY_TAG,
        MISSING_ITEM,
        /** The boss has no table of its own. */
        NO_OWN_TABLE,
        /** A file in {@code drop_rows}, {@code drop_sources}, {@code drop_rules}, {@code groups} or {@code steps} can't be used, or a part of it. */
        BROKEN_FILE,
        /** More rows than the page shows. */
        TOO_MANY_ROWS,
        /** A loot modifier is for a table that does not exist. */
        LOST_MODIFIER,
        /** A kind of loot modifier nobody here can read, and it names neither a table nor an item. */
        UNKNOWN_MODIFIER,
        /** A file in {@code drop_sources} is for a mob that only drops its own table, see {@code only_own_loot}. */
        IGNORED_SOURCE,
        /** The tier in the file is another one than the tag gives. */
        TIER_CONFLICT,
        /** So much health that it may be a boss nobody has recognized. */
        POSSIBLE_BOSS,
        /** The book has no quest for this boss. Only looked at if there is a book. */
        NO_QUEST,
        /** A file names a quest the book does not have. */
        MISSING_QUEST;

        /** As in the field {@code accepted} of a file. */
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
