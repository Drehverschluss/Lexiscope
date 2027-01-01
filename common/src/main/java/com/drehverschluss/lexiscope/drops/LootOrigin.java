package com.drehverschluss.lexiscope.drops;

/** How a loot table comes to a mob. */
public enum LootOrigin {
    /** The table of the mob itself. */
    OWN,
    /** Named in the file of the mob. */
    FILE,
    /** Given to several mobs by a file in {@code drop_sources}. */
    SOURCE,
    /** Added by a loot modifier. */
    MODIFIER,
    /** In no table at all, the file of the mob names the item. */
    EXTRA
}
