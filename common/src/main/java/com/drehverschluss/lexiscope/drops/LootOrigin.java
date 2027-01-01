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
    /** Some items of this table are added to the drops, see {@link DropSource.Out#pool}. */
    POOL,
    /** A script or a mod gives it to many mobs, a file in {@code drop_rules} says so. */
    RULE,
    /** In no table at all, the file of the mob names the item. */
    EXTRA,
    /** In no table at all, the mob wears or holds it. */
    EQUIPMENT
}
