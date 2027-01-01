package com.drehverschluss.lexiscope.drops;

import java.util.Optional;
import net.minecraft.world.item.ItemStack;

/**
 * One entry of a loot table, as the view of loot tables shows it.
 *
 * @param item empty if it is no single item
 * @param id of the item, the tag (with #) or the other table, otherwise the kind of entry
 * @param chance that it is drawn when the table is rolled once, empty if that is not sure
 */
public record TableEntry(Kind kind, ItemStack item, String id, int weight, Optional<Double> chance) {
    public enum Kind {
        ITEM,
        /** All items of a tag at once. */
        TAG,
        TABLE,
        /** A chance for nothing. */
        NOTHING,
        /** Of another mod. */
        OTHER
    }
}
