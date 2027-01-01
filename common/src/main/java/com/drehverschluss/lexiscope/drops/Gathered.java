package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.MobEntry.ExtraDrop;
import com.drehverschluss.lexiscope.data.Range;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Everything the installed {@link DropSource}s add to one table. */
final class Gathered implements DropSource.Out {
    /** @param when null for always */
    record Table(ResourceLocation id, LootMath.Chance when, @Nullable JsonElement conditions, LootOrigin origin, String from) {
        Drops.Use use() {
            return new Drops.Use(Optional.of(id), when.exact() ? Optional.of(when.p()) : Optional.empty(), origin, from);
        }
    }

    /** @param when with a chance nobody knows if only the other mod knows it */
    record Extra(ExtraDrop drop, LootMath.Chance when, String from) {}

    record Row(DropSource.Roll roll, LootMath.Chance when, LootOrigin origin, String from) {}

    record Pool(ResourceLocation table, int count, int most, Predicate<ItemStack> without, String from) {}

    /** @param table null if it is {@code inline} */
    record TableRow(DropFiles.Look look, @Nullable ResourceLocation table, @Nullable JsonObject inline, double chance, String from) {}

    /** A table that is rolled once more. @param isShown its own items stand somewhere else */
    record Alone(ResourceLocation table, double chance, boolean isShown, String from) {}

    record Equipped(DropFiles.Look look, List<DropSource.Piece> pieces, String from) {}

    final List<Table> tables = new ArrayList<>();
    final List<Extra> extras = new ArrayList<>();
    final List<Row> rows = new ArrayList<>();
    final List<Pool> pools = new ArrayList<>();
    final List<TableRow> tableRows = new ArrayList<>();
    final List<Equipped> equipped = new ArrayList<>();
    final List<Alone> alone = new ArrayList<>();
    boolean asks, isDressed;
    private final LootMath math;

    /** @param math of the table, decides the conditions */
    Gathered(LootMath math) {
        this.math = math;
    }

    void ask(Consumer<DropSource> question) {
        for (DropSource source : DropSources.all()) DropSources.ask(source, one -> {
            question.accept(one);
            return true;
        }, false);
    }

    /** Null for what has nothing to do with this table. Most modifiers are for other ones. Only what depends on the kill or the place is worth a word. */
    @Nullable
    private LootMath.Chance when(@Nullable JsonElement conditions, boolean isSure) {
        LootMath.Chance chance = math.all(conditions);
        if (chance.isNever() && (chance.why() == null || chance.why().kind() == Why.Kind.CONDITIONS)) return null;
        return isSure ? chance : chance.and(LootMath.Chance.UNKNOWN);
    }

    private void table(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from, boolean isSure) {
        LootMath.Chance when = when(conditions, isSure);
        if (when != null) tables.add(new Table(table, when, conditions, origin, from));
    }

    @Override
    public void table(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from) {
        table(table, conditions, origin, from, true);
    }

    @Override
    public void maybeTable(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from) {
        table(table, conditions, origin, from, false);
    }

    @Override
    public void item(ExtraDrop drop, String from) {
        extras.add(new Extra(drop, LootMath.Chance.ALWAYS, from));
    }

    @Override
    public void maybeItem(ResourceLocation item, @Nullable JsonElement conditions, String from) {
        LootMath.Chance when = when(conditions, false);
        if (when != null) extras.add(new Extra(new ExtraDrop(item, 1, Range.of(1), Optional.empty(), Optional.empty()), when, from));
    }

    @Override
    public void row(DropSource.Roll row, @Nullable JsonElement conditions, LootOrigin origin, String from) {
        LootMath.Chance when = when(conditions, true);
        if (when != null && !row.items().isEmpty()) rows.add(new Row(row, when, origin, from));
    }

    @Override
    public void asksPlayer() {
        asks = true;
    }

    @Override
    public void pool(ResourceLocation table, int count, int most, Predicate<ItemStack> without, String from) {
        if (count > 0) pools.add(new Pool(table, count, most, without, from));
    }

    @Override
    public void tableRow(DropFiles.Look look, ResourceLocation table, double chance, String from) {
        tableRows.add(new TableRow(look, table, null, chance, from));
    }

    @Override
    public void tableRow(DropFiles.Look look, JsonObject table, double chance, String from) {
        tableRows.add(new TableRow(look, null, table, chance, from));
    }

    @Override
    public void equips(DropFiles.Look look, List<DropSource.Piece> pieces, String from) {
        equipped.add(new Equipped(look, pieces, from));
    }

    @Override
    public void dressesItself() {
        isDressed = true;
    }

    @Override
    public void rolledAlone(ResourceLocation table, String from) {
        alone.add(new Alone(table, 1, false, from));
    }

    @Override
    public void addedTo(ResourceLocation table, double chance, String from) {
        alone.add(new Alone(table, chance, true, from));
    }
}
