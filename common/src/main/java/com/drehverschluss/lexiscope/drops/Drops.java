package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.Range;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Everything one mob drops, for a kill by a player without Looting.
 *
 * @param lines the single items, without those of the rows. The ones that only this mob has come first, then by chance
 * @param rows in the order of the files, only those this mob has
 * @param uses the tables behind it, the own one first
 * @param tables all tables that can be reached from there, also the missing ones
 * @param asksPlace at another place it can be something else
 */
public record Drops(List<Line> lines, List<Row> rows, List<Use> uses, Set<ResourceLocation> tables, boolean asksPlace) {
    static final Drops NOTHING = new Drops(List.of(), List.of(), List.of(), Set.of(), false);

    /**
     * For a player who may know what there is, but not how often and how much. Also in another order: the usual one begins with what comes most often.
     */
    public Drops withoutNumbers() {
        return new Drops(lines.stream().map(Line::withoutNumbers).sorted(Comparator.comparing((Line line) -> !line.only).thenComparing(line -> name(line.item)).thenComparing(Line::note)).toList(),
                rows.stream().map(Row::withoutNumbers).toList(), uses, tables, asksPlace);
    }

    private static String name(ItemStack item) {
        return BuiltInRegistries.ITEM.getKey(item.getItem()) + " " + item.getComponentsPatch();
    }

    /**
     * @param chance for at least one of it in a kill, empty if something is in the way that Lexiscope does not understand or that is not met in a usual kill
     * @param amount how many if any
     * @param average over many kills, also those without it
     * @param only no other place is known to get it from
     * @param use where it comes from, a place in {@link Drops#uses}
     * @param why it does not come in a usual kill at this place, empty if it does or if nobody knows
     * @param variants only mobs of these sizes or colors have it, translation keys. Empty if all of them have it
     * @param pool the same number for everything a kill gives at most one of, all equally likely and for the same reason. 0 for everything else
     * @param worn it is equipment of the mob
     */
    public record Line(ItemStack item, Optional<Double> chance, Range amount, double average, boolean only, Recipes.Uses made, String note, int use, Optional<Why> why, List<String> variants, int pool, Worn worn) {
        private Line withoutNumbers() {
            return new Line(item.copyWithCount(1), Optional.empty(), Range.of(0), 0, only, made, note, use, why, variants, pool, worn);
        }
    }

    /** How a mob comes to something it wears or holds. */
    public enum Worn {
        /** It is no equipment. */
        NO,
        /** Every one of them has it. */
        ALWAYS,
        /** Only some of them wear it, or hold it. */
        ARMOR, HELD;

        static Worn of(EquipmentSlot slot) {
            return slot.getType() == EquipmentSlot.Type.HAND ? HELD : ARMOR;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * @param id the file it is from
     * @param table empty if the items are in no table
     * @param chance for at least one item of it in a kill
     * @param items every item with its own chance in a kill. If the row does not come here, the ones that come elsewhere
     * @param why it does not come in a usual kill at this place
     * @param pieces only for a pool of which nobody can say what comes, then {@code chance} and the chances of the items are empty
     * @param isAlsoInPool some of the items can also come out of such a pool, so the numbers are the ones of the own roll and not the whole chance
     */
    public record Row(DropFiles.Look look, ResourceLocation id, Optional<ResourceLocation> table, Optional<Double> chance, Range amount, List<Item> items, int use, Optional<Why> why, Optional<Pieces> pieces, boolean isAlsoInPool) {
        public Row(DropFiles.Look look, ResourceLocation id, Optional<ResourceLocation> table, Optional<Double> chance, Range amount, List<Item> items, int use, Optional<Why> why) {
            this(look, id, table, chance, amount, items, use, why, Optional.empty(), false);
        }

        private Row withoutNumbers() {
            return new Row(look, id, table, Optional.empty(), Range.of(0), items.stream().map(one -> new Item(one.item.copyWithCount(1), Optional.empty())).sorted(Comparator.comparing(one -> name(one.item))).toList(), use, why, pieces.map(one -> new Pieces(0, 0)), false);
        }

        Row alsoInPool() {
            return new Row(look, id, table, chance, amount, items, use, why, pieces, true);
        }
    }

    /**
     * @param count so many kinds of items come, fewer if the pool gives fewer. 0 if the player may not know it
     * @param most together with everything else the mob drops there are never more stacks, 0 without such a limit
     */
    public record Pieces(int count, int most) {}

    public record Item(ItemStack item, Optional<Double> chance) {}

    /**
     * @param table empty for items that are in no table
     * @param chance for the whole table, empty if that is not sure
     * @param from the file or mod that gives it to this mob
     */
    public record Use(Optional<ResourceLocation> table, Optional<Double> chance, LootOrigin origin, String from) {}
}
