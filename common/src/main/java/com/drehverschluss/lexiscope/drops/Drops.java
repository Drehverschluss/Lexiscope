package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.Range;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Everything one mob drops, for a kill by a player without Looting.
 *
 * @param lines the single items, without those of the rows. The ones that only this mob has come first, then by chance
 * @param rows in the order of the files, only those this mob has
 * @param uses the tables behind it, the own one first
 * @param tables all tables that can be reached from there, also the missing ones
 */
public record Drops(List<Line> lines, List<Row> rows, List<Use> uses, Set<ResourceLocation> tables) {
    /**
     * @param chance for at least one of it in a kill, empty if something is in the way that Lexiscope does not understand or that is not met in a usual kill
     * @param amount how many if any
     * @param average over many kills, also those without it
     * @param only no other place is known to get it from
     * @param use where it comes from, a place in {@link Drops#uses}
     */
    public record Line(ItemStack item, Optional<Double> chance, Range amount, double average, boolean only, Recipes.Uses made, String note, int use) {}

    /**
     * @param chance for at least one item of it in a kill
     * @param items every item with its own chance in a kill
     */
    public record Row(DropFiles.Row file, ResourceLocation id, Optional<Double> chance, Range amount, List<Item> items, int use) {}

    public record Item(ItemStack item, Optional<Double> chance) {}

    /**
     * @param table empty for items that are in no table
     * @param chance for the whole table, empty if that is not sure
     * @param from the file or mod that gives it to this mob
     */
    public record Use(Optional<ResourceLocation> table, Optional<Double> chance, LootOrigin origin, String from) {}
}
