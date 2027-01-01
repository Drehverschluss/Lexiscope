package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.data.RuleFiles.Need;
import com.drehverschluss.lexiscope.data.RuleFiles.Place;
import com.drehverschluss.lexiscope.data.RuleFiles.Pool;
import com.drehverschluss.lexiscope.data.RuleFiles.Rule;
import com.drehverschluss.lexiscope.places.Here;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The lines that come from files in {@code drop_rules}. */
final class RuleRows {
    /** What one roll of a table gives: everything together, and every item. */
    record Rolled(Optional<Double> chance, Range amount, List<Drops.Item> items) {}

    /** @param file where it stands */
    record Made(Drops.Row row, ResourceLocation file) {}

    private final LootMath math;
    @Nullable
    private final Here here;
    private final Function<ResourceLocation, Rolled> tables;
    private boolean asksPlace;

    /** @param math looks at places, its table does not matter */
    RuleRows(LootMath math, @Nullable Here here, Function<ResourceLocation, Rolled> tables) {
        this.math = math;
        this.here = here;
        this.tables = tables;
    }

    /** Has anything depended on the place. */
    boolean asksPlace() {
        return asksPlace || math.asksPlace();
    }

    static Optional<String> source(CodexMob mob) {
        if (mob.special().isPresent()) return mob.special().get().file().content().ruleSource();
        return mob.isBoss() || mob.kind() != MobKind.HOSTILE ? Optional.empty() : Optional.of(RuleFiles.NORMAL);
    }

    /** @param use the place these rows get in {@link Drops#uses}, one after the other */
    List<Made> of(CodexMob mob, int use) {
        Optional<String> source = source(mob);
        List<Made> rows = new ArrayList<>();
        if (source.isEmpty()) return rows;
        for (DropFiles.Named<RuleFiles.Rules> file : RuleFiles.current().files()) for (Rule rule : file.content().rows()) {
            if (rule.places().isEmpty() ? rule.chance().containsKey(source.get()) : rule.sources().contains(source.get())) {
                rows.add(new Made(row(file, rule, source.get(), use + rows.size()), file.file()));
            }
        }
        return rows;
    }

    private Drops.Row row(DropFiles.Named<RuleFiles.Rules> file, Rule rule, String source, int use) {
        Optional<Place> place = Optional.empty();
        Optional<Why> why = missing(rule.need()).or(() -> rule.pools().isEmpty() ? Optional.empty() : closed(rule.pools()));
        if (why.isEmpty() && !rule.places().isEmpty()) {
            Why all = null;
            for (Place one : rule.places()) {
                LootMath.Chance fits = math.place(one.where());
                if (!fits.isNever()) {
                    place = Optional.of(one);
                    break;
                }
                all = all == null ? fits.why() : all.or(fits.why());
            }
            if (place.isEmpty()) why = Optional.of(all);
        }
        if (why.filter(one -> one.kind().isPlace).isPresent() && rule.where().isPresent()) why = Optional.of(new Why(Why.Kind.WORDS, List.of(rule.where().get())));

        boolean isSure = why.isEmpty() && !isMaybe(rule.need());
        double chance = place.map(Place::chance).orElseGet(() -> rule.chance().getOrDefault(source, 0.0));
        if (rule.worldTier() && here != null && here.worldTier().isPresent()) {
            asksPlace = true;
            chance = Math.min(1, chance * file.content().factor(here.worldTier().get()));
        }
        // What can come somewhere else also shows, only without numbers.
        Optional<ResourceLocation> table = place.flatMap(Place::table).or(rule::table).or(() -> rule.places().stream().flatMap(one -> one.table().stream()).findFirst());
        List<Drops.Item> items = new ArrayList<>();
        Range amount = Range.of(1);
        Optional<Double> all = Optional.of(1.0);
        if (rule.pools().isEmpty()) {
            Rolled rolled = tables.apply(table.orElseThrow());
            all = rolled.chance;
            amount = rolled.amount;
            items.addAll(rolled.items);
        } else {
            List<Pool> open = rule.pools().stream().filter(pool -> missing(pool.need()).isEmpty()).toList();
            List<Item> possible = (open.isEmpty() ? rule.pools() : open).stream().flatMap(pool -> LootTables.tag(pool.tag().toString()).stream()).distinct().toList();
            // Between several pools only the script knows how it chooses.
            possible.forEach(item -> items.add(new Drops.Item(new ItemStack(item), open.size() == 1 ? Optional.of(1.0 / possible.size()) : Optional.empty())));
            if (possible.isEmpty()) all = Optional.empty();
        }
        double whole = chance;
        List<Drops.Item> shown = items.stream().map(item -> new Drops.Item(item.item(), isSure ? item.chance().map(p -> p * whole) : Optional.empty())).toList();
        return new Drops.Row(rule.look().noted(place.flatMap(Place::note)), file.file(), table, isSure ? all.map(p -> p * whole) : Optional.empty(), amount, shown, use, why);
    }

    /** Empty if it is reached, or maybe reached. */
    private Optional<Why> missing(Need need) {
        if (need.equals(Need.NOTHING)) return Optional.empty();
        asksPlace = true;
        boolean tier = need.worldTier().isPresent() && here != null && here.worldTier().filter(now -> now >= need.worldTier().get()).isPresent();
        boolean level = need.level().isPresent() && here != null && here.mobLevel().filter(now -> now.max() >= need.level().get()).isPresent();
        return tier || level ? Optional.empty() : Optional.of(need.level().map(from -> new Why(Why.Kind.LEVEL, List.of(String.valueOf(from)))).orElse(Why.PLACE));
    }

    /** Only some of the levels at this place are high enough. */
    private boolean isMaybe(Need need) {
        return need.level().isPresent() && here != null && here.mobLevel().filter(now -> now.min() < need.level().get()).isPresent() && here.worldTier().filter(now -> need.worldTier().isPresent() && now >= need.worldTier().get()).isEmpty();
    }

    /** All pools need more than there is here, then the one that needs the least says how much. */
    private Optional<Why> closed(List<Pool> pools) {
        List<Optional<Why>> all = pools.stream().map(pool -> missing(pool.need())).toList();
        if (all.stream().anyMatch(Optional::isEmpty)) return Optional.empty();
        return all.stream().map(Optional::orElseThrow).min(java.util.Comparator.comparingInt(why -> why.kind() == Why.Kind.LEVEL ? Integer.parseInt(why.what().getFirst()) : Integer.MAX_VALUE));
    }
}
