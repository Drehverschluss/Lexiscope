package com.drehverschluss.lexiscope.drops;

/**
 * Something about a loot table that is probably a mistake.
 *
 * @param what the id it is about
 * @param better the id that was probably meant, or a list of what is missing. Empty if nobody knows
 */
public record Problem(Kind kind, String what, String better) {
    public enum Kind {
        /** There is no such table. */
        MISSING_TABLE,
        /** There is a file, but the game could not read it. {@code better} names the items that don't exist. */
        BROKEN_TABLE,
        /** The table never gives anything. */
        EMPTY_TABLE,
        MISSING_TAG,
        /** The tag exists, but no item is in it. */
        EMPTY_TAG
    }
}
