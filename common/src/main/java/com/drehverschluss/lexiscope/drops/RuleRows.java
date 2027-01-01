package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.codex.MobTags;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.data.RuleFiles.Name;
import com.drehverschluss.lexiscope.data.RuleFiles.Need;
import com.drehverschluss.lexiscope.data.RuleFiles.Pick;
import com.drehverschluss.lexiscope.data.RuleFiles.Place;
import com.drehverschluss.lexiscope.data.RuleFiles.Pool;
import com.drehverschluss.lexiscope.data.RuleFiles.Rule;
import com.drehverschluss.lexiscope.data.RuleFiles.Stage;
import com.drehverschluss.lexiscope.places.Here;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

/** The lines that come from files in {@code drop_rules}. */
final class RuleRows {
    /** What one roll of a table gives: everything together, and every item. */
    record Rolled(Optional<Double> chance, Range amount, List<Drops.Item> items) {}

    interface Tables {
        /** Just the table. */
        Rolled roll(ResourceLocation table);

        /** As if a player opened a chest with it, with everything mods put into it. The chance is the one for anything at all. */
        Rolled open(ResourceLocation table);
    }

    /** @param file where it stands */
    record Made(Drops.Row row, ResourceLocation file) {}

    private final LootMath math;
    @Nullable
    private final Here here;
    private final Tables tables;
    private boolean asksPlace;

    /** @param math looks at places, its table does not matter */
    RuleRows(LootMath math, @Nullable Here here, Tables tables) {
        this.math = math;
        this.here = here;
        this.tables = tables;
    }

    /** Has anything depended on the place. */
    boolean asksPlace() {
        return asksPlace || math.asksPlace();
    }

    /** Whose chances count for this mob. */
    static Optional<String> source(CodexMob mob) {
        if (mob.special().isPresent()) return mob.special().get().file().content().ruleSource();
        if (mob.isBoss()) return Optional.of(mob.miniboss() ? RuleFiles.MINIBOSS : RuleFiles.BOSS);
        // Whoever always belongs to such an entry is no usual mob.
        return group(mob.type()).or(() -> mob.kind() == MobKind.HOSTILE ? Optional.of(RuleFiles.NORMAL) : Optional.empty());
    }

    private static Optional<String> group(EntityType<?> type) {
        return GroupFiles.current().groups().stream().map(DropFiles.Named::content).filter(group -> group.marker().isEmpty() && group.ruleSource().isPresent() && group.members().stream().anyMatch(one -> MobTags.fits(type, one)))
                .flatMap(group -> group.ruleSource().stream()).findFirst();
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
        List<Pool> pools = rule.choice().pools();
        Optional<Place> place = Optional.empty();
        Optional<Why> why = missing(rule.need()).or(() -> pools.isEmpty() ? Optional.empty() : closed(pools));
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
        } else if (rule.worldTier() && file.content().factor(1) != file.content().factor(Integer.MAX_VALUE)) {
            // Nobody asks yet, so it is not known for which World Tier.
            asksPlace = true;
            isSure &= here != null;
        }
        // What can come somewhere else also shows, only without numbers.
        Optional<Name> name = rule.table().isPresent() ? rule.table() : Optional.empty();
        Optional<ResourceLocation> table = place.flatMap(Place::table).or(() -> name.map(one -> one.at(1))).or(() -> rule.places().stream().flatMap(one -> one.table().stream()).findFirst());
        Rolled rolled;
        if (!pools.isEmpty()) rolled = pools(rule);
        else if (name.filter(Name::hasStage).isPresent() && place.flatMap(Place::table).isEmpty()) {
            List<Map<Integer, Double>> stages = stages(rule.stage().orElseThrow(), Integer.MAX_VALUE);
            Map<Integer, Double> all = one(stages);
            table = Optional.of(name.get().at(all.keySet().iterator().next()));
            rolled = mixed(all, stages.size() == 1, stage -> roll(rule, name.get().at(stage)));
        } else rolled = roll(rule, table.orElseThrow());

        double whole = chance;
        boolean hasNumbers = isSure;
        List<Drops.Item> shown = rolled.items.stream().map(item -> new Drops.Item(item.item(), hasNumbers ? item.chance().map(p -> p * whole) : Optional.empty())).toList();
        return new Drops.Row(rule.look().noted(place.flatMap(Place::note)), file.file(), table, isSure ? rolled.chance.map(p -> p * whole) : Optional.empty(), rolled.amount, shown, use, why);
    }

    private Rolled roll(Rule rule, ResourceLocation table) {
        return rule.oneOfChest() ? tables.open(table) : tables.roll(table);
    }

    // ------------------------------------------------------------ stages

    /** How likely every stage is, for every level the mob can have here. One if it is the same for all of them. */
    private List<Map<Integer, Double>> stages(Stage stage, int most) {
        asksPlace = true;
        Range levels = here == null ? Range.of(1) : here.mobLevel().orElse(Range.of(1));
        int tier = here == null ? 0 : here.worldTier().orElse(0);
        return IntStream.rangeClosed((int) levels.min(), (int) Math.min(levels.max(), levels.min() + 1000)).mapToObj(level -> stage.of(level, tier, most)).distinct().toList();
    }

    /** All stages that are possible, the usual one first. */
    private static Map<Integer, Double> one(List<Map<Integer, Double>> stages) {
        Map<Integer, Double> all = new LinkedHashMap<>();
        for (Map<Integer, Double> one : stages) new TreeMap<>(one).descendingMap().forEach((stage, p) -> all.merge(stage, p / stages.size(), Double::sum));
        return all;
    }

    private interface Stages {
        Rolled at(int stage);
    }

    /** @param isSure the chances of the stages are known */
    private static Rolled mixed(Map<Integer, Double> stages, boolean isSure, Stages roll) {
        Map<LootMath.Kind, Optional<Double>> items = new LinkedHashMap<>();
        Optional<Double> chance = Optional.of(0.0);
        Range amount = null;
        boolean isSame = true;
        Double first = null;
        for (Map.Entry<Integer, Double> stage : stages.entrySet()) {
            Rolled one = roll.at(stage.getKey());
            double p = stage.getValue();
            if (first == null) first = one.chance.orElse(-1.0);
            isSame &= Math.abs(first - one.chance.orElse(-1.0)) < 1e-9;
            chance = chance.flatMap(sum -> one.chance.map(own -> sum + own * p));
            amount = amount == null ? one.amount : amount.with(one.amount);
            for (Drops.Item item : one.items) items.merge(LootMath.Kind.of(item.item()), item.chance().map(own -> own * p), (a, b) -> a.flatMap(x -> b.map(y -> x + y)));
        }
        List<Drops.Item> all = new ArrayList<>();
        items.forEach((kind, p) -> all.add(new Drops.Item(kind.stack(), isSure ? p : Optional.empty())));
        // If every stage is equally likely to give something, it does not matter which one it is.
        return new Rolled(isSure || isSame ? chance : Optional.empty(), amount == null ? Range.of(1) : amount, all);
    }

    // ------------------------------------------------------------ pools

    private static List<Item> items(Rule rule, ResourceLocation tag) {
        return LootTables.tag(tag.toString()).stream().distinct().filter(item -> rule.choice().without().stream().noneMatch(one -> fits(item, one))).toList();
    }

    private static boolean fits(Item item, TagOrElementLocation one) {
        return one.tag() ? item.builtInRegistryHolder().tags().anyMatch(tag -> tag.location().equals(one.id())) : BuiltInRegistries.ITEM.getKey(item).equals(one.id());
    }

    private Rolled pools(Rule rule) {
        List<Pool> all = rule.choice().pools(), open = all.stream().filter(pool -> missing(pool.need()).isEmpty()).toList();
        List<Pool> these = open.isEmpty() ? all : open;
        boolean isSure = open.stream().noneMatch(pool -> isMaybe(pool.need())) && !open.isEmpty();
        Optional<Pick> pick = these.size() == 1 ? Optional.of(Pick.POOL) : rule.choice().pick();
        int weights = these.stream().mapToInt(Pool::weight).sum();
        Map<Item, Double> items = new LinkedHashMap<>();
        double chance = 0;
        boolean isSameChance = true;
        for (Pool pool : these) {
            List<Map<Integer, Double>> levels = pool.tag().hasStage() ? stages(rule.stage().orElseThrow(), pool.mostStage()) : List.of(Map.of(1, 1.0));
            isSure &= levels.size() == 1;
            for (Map.Entry<Integer, Double> stage : one(levels).entrySet()) {
                List<Item> possible = items(rule, pool.tag().at(stage.getKey()));
                // All of them count the same, or the pools do and then their items among each other.
                double share = stage.getValue() * (pick.filter(one -> one == Pick.ITEM).isPresent() ? 1 : (double) pool.weight() / weights / Math.max(1, possible.size()));
                possible.forEach(item -> items.merge(item, share, Double::sum));
                if (!possible.isEmpty()) chance += stage.getValue() * pool.weight() / weights;
                else isSameChance = false;
            }
        }
        if (items.isEmpty()) return new Rolled(Optional.empty(), Range.of(1), List.of());
        boolean isByItem = pick.filter(one -> one == Pick.ITEM).isPresent(), hasNumbers = isSure && pick.isPresent();
        double sum = isByItem ? items.values().stream().mapToDouble(one -> one).sum() : 1;
        List<Drops.Item> shown = new ArrayList<>();
        items.forEach((item, share) -> shown.add(new Drops.Item(new LootMath.Kind(item, DataComponentPatch.EMPTY).stack(), hasNumbers ? Optional.of(share / sum) : Optional.empty())));
        // Without an empty pool one always comes, whichever pool it is.
        return new Rolled(isByItem || isSameChance ? Optional.of(1.0) : hasNumbers ? Optional.of(chance) : Optional.empty(), Range.of(1), shown);
    }

    // ------------------------------------------------------------ what has to be reached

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
        return all.stream().map(Optional::orElseThrow).min(Comparator.comparingInt(why -> why.kind() == Why.Kind.LEVEL ? Integer.parseInt(why.what().getFirst()) : Integer.MAX_VALUE));
    }
}
