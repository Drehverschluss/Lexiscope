package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.places.Here;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctions;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * Works out what a loot table gives, without rolling it. Follows {@code LootPool}, {@code LootPoolEntryContainer} and {@code LootItemFunction} of the game step by
 * step, for a kill by a player without Looting. Whatever is not surely understood makes a drop inexact, then nobody shows a number for it. Conditions about the place
 * are decided for the place of the one who asks, time and weather never.
 */
final class LootMath {
    /** A condition of NeoForge for loot modifiers. Only a text, so the game alone does not mind. */
    static final String TABLE_ID = "neoforge:loot_table_id";
    /** What NeoForge calls a table that does not exist. Mods roll such tables too, and all loot modifiers count for them. */
    private static final String NO_TABLE = "neoforge:unknown_loot_table";
    /** More combinations of entries than this are not worth the time. */
    private static final int MOST_SCENES = 4096;
    /** Functions that change neither which item it is nor how many, as long as nobody has Looting. Some of them roll what the item looks like, so the plain item is shown. */
    private static final Set<String> KEEPS = Set.of("enchanted_count_increase", "set_damage", "set_attributes", "set_stew_effect", "copy_name", "copy_components", "copy_custom_data", "copy_state", "set_contents",
            "modify_contents", "set_loot_table", "explosion_decay", "apply_bonus", "fill_player_head", "set_instrument", "set_fireworks", "set_firework_explosion", "set_book_cover", "set_written_book_pages",
            "set_writable_book_pages", "toggle_tooltips", "set_ominous_bottle_amplifier");
    /** Functions that always do the same to the item, so it is shown with them. */
    private static final Set<String> SHOWN = Set.of("set_components", "set_potion", "set_name", "set_lore", "set_custom_data", "set_custom_model_data", "set_banner_pattern");

    /** An item with its components, without a number. */
    record Kind(Item item, DataComponentPatch components) {
        static Kind of(ItemStack stack) {
            return new Kind(stack.getItem(), stack.getComponentsPatch());
        }

        ItemStack stack() {
            return new ItemStack(BuiltInRegistries.ITEM.wrapAsHolder(item), 1, components);
        }
    }

    /**
     * What is counted.
     *
     * @param row the table of a drop row it came from, or its file if it has no table. Null outside of rows
     * @param kind null for everything together
     */
    record Target(@Nullable ResourceLocation row, @Nullable Kind kind) {
        /** How many stacks there are, whatever is in them. */
        static final Target STACKS = new Target(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stacks"), null);
    }

    /**
     * What is counted on its own.
     *
     * @param tables everything that comes from one of them
     * @param items everything from a single pool that only has such items, by the file of the row
     */
    record Rows(Set<ResourceLocation> tables, Map<ResourceLocation, Set<Item>> items) {
        static final Rows NONE = new Rows(Set.of(), Map.of());
    }

    /**
     * What a table is rolled for.
     *
     * @param isChest a player opens it, nobody has died
     * @param others the same for other kinds of mobs, if it is about all of them
     * @param isAnybody it can also be a mob nobody has thought of
     */
    record Situation(LootParams params, LootContext context, boolean isChest, List<LootContext> others, boolean isAnybody) {
        static Situation of(LootParams params, boolean isChest) {
            return new Situation(params, new LootContext.Builder(params).create(Optional.empty()), isChest, List.of(), false);
        }

        Situation with(List<Situation> others) {
            return new Situation(params, context, isChest, others.stream().map(Situation::context).toList(), others.isEmpty());
        }
    }

    /** @param exact false if something on the way was not understood */
    record Amount(double[] chances, boolean exact) {
        private static final Amount NOTHING = new Amount(Chances.NOTHING, true);

        Amount and(Amount other) {
            return new Amount(Chances.sum(chances, other.chances), exact && other.exact);
        }

        Amount after(Chance chance) {
            return new Amount(Chances.either(chance.p, chances, Chances.NOTHING), exact && chance.exact);
        }
    }

    /** @param why only for what never happens, and null if that is meant to be so */
    record Chance(double p, boolean exact, @Nullable Why why) {
        static final Chance ALWAYS = new Chance(1, true), NEVER = new Chance(0, true), UNKNOWN = new Chance(1, false);

        Chance(double p, boolean exact) {
            this(p, exact, null);
        }

        static Chance never(Why why) {
            return new Chance(0, true, why);
        }

        Chance and(Chance other) {
            // Without a reason it can never come, nothing else matters then.
            Why both = !isNever() ? other.why : !other.isNever() || why == null ? why : other.why;
            return new Chance(p * other.p, exact && other.exact || isNever() || other.isNever(), both);
        }

        Chance not() {
            return exact ? new Chance(1 - p, true, p >= 1 ? Why.CONDITIONS : null) : UNKNOWN;
        }

        boolean isNever() {
            return p <= 0 && exact;
        }
    }

    /**
     * One of several single items a pool gives at most one of.
     *
     * @param share how likely it is drawn in a roll, in billionths, or below 0 its weight if it can't be drawn. Only the same number is the same chance
     */
    record Pick(JsonObject pool, long share) {}

    /** What one roll of a table gives. */
    static final class Result {
        final Map<Target, Amount> amounts = new LinkedHashMap<>();
        /** Only what comes from a single pool, and never more than one item of it. */
        final Map<Target, Pick> picks = new HashMap<>();
        /** Only possible under a condition that is not met in a usual kill here. */
        final Map<Target, Why> sometimes = new LinkedHashMap<>();

        void never(Target target, @Nullable Why why) {
            sometimes.merge(target, why == null ? Why.CONDITIONS : why, Why::or);
        }

        void add(Target target, Amount amount) {
            amounts.merge(target, amount, Amount::and);
        }

        private Set<Target> targets() {
            Set<Target> all = new LinkedHashSet<>(amounts.keySet());
            all.addAll(sometimes.keySet());
            return all;
        }

        void add(Result other) {
            Set<Target> known = targets();
            for (Target target : other.targets()) {
                // From two places, so it can also come together with the others.
                if (known.contains(target)) picks.remove(target);
                else if (other.picks.containsKey(target)) picks.put(target, other.picks.get(target));
            }
            other.amounts.forEach(this::add);
            other.sometimes.forEach(this::never);
        }

        /** The same mob with another level. Only what is the same for both has a number. */
        Result or(Result other) {
            Result result = new Result();
            Set<Target> all = targets();
            all.addAll(other.targets());
            for (Target target : all) {
                Amount a = amounts.get(target), b = other.amounts.get(target);
                if (a != null || b != null) result.amounts.put(target, DropBook.both(a == null ? Amount.NOTHING : a, b == null ? Amount.NOTHING : b));
                else result.sometimes.put(target, sometimes.containsKey(target) ? sometimes.get(target) : other.sometimes.get(target));
                if (Objects.equals(picks.get(target), other.picks.get(target)) && picks.containsKey(target)) result.picks.put(target, picks.get(target));
            }
            return result;
        }

        Result after(Chance chance) {
            Result result = new Result();
            result.picks.putAll(picks);
            if (chance.isNever()) amounts.keySet().forEach(target -> result.never(target, chance.why));
            else amounts.forEach((target, amount) -> result.amounts.put(target, amount.after(chance)));
            sometimes.forEach((target, why) -> {
                if (!result.sometimes.containsKey(target)) result.never(target, why);
            });
            return result;
        }
    }

    /** One entry of a pool that can be drawn. @param item only for the single items of a tag */
    private record Leaf(JsonObject entry, @Nullable Item item, int weight) {}

    /** @param worked tells groups of entries whether to go on */
    private record Scene(double p, boolean worked, List<Leaf> leaves) {}

    /** An entry as the loot table view shows it. @param item empty if it is no single item @param chance that it is drawn at least once, empty if that is not sure */
    record Drawn(JsonObject entry, ItemStack item, int weight, Optional<Double> chance) {}

    private final LootTables tables;
    private final Situation now;
    private final LootContext context;
    private final List<LootContext> others;
    private final boolean isAnybody;
    private final Rows rows;
    /** The table a kill starts with. */
    private final ResourceLocation root;
    /** Null if the place does not matter to whoever asks. */
    @Nullable
    private final Here here;
    private boolean asksPlace, asksLevel;
    private final List<ResourceLocation> visited = new ArrayList<>();

    LootMath(LootTables tables, Situation now, ResourceLocation root, Rows rows, @Nullable Here here) {
        this.here = here;
        this.tables = tables;
        this.now = now;
        context = now.context;
        others = now.others;
        isAnybody = now.isAnybody;
        this.root = root;
        this.rows = rows;
    }

    /** Has any condition looked at the place, or at something else that is different for everybody who asks. */
    boolean asksPlace() {
        return asksPlace;
    }

    /** Has any condition looked at the level of the mob. */
    boolean asksLevel() {
        return asksLevel;
    }

    /** The table the math starts with. Nobody draws from a table that is missing. */
    Result roll() {
        Result result = new Result();
        nested(root, List.of(), result);
        return result;
    }

    /** A table that is in no file. */
    Result roll(JsonObject table) {
        Result result = new Result();
        table(table, List.of(), result);
        return result;
    }

    // ------------------------------------------------------------ tables and pools

    private void nested(ResourceLocation id, List<JsonObject> outer, Result out) {
        JsonObject json = tables.json(id);
        if (json == null || visited.contains(id)) return; // the game also gives nothing for a table inside of itself
        visited.add(id);
        Result inner = new Result();
        table(json, outer, inner);
        visited.removeLast();
        if (!rows.tables.contains(id)) {
            out.add(inner);
            return;
        }
        inner.amounts.forEach((target, amount) -> out.add(inRow(target, id), amount));
        inner.sometimes.forEach((target, why) -> out.never(inRow(target, id), why));
    }

    private static Target inRow(Target target, ResourceLocation row) {
        return target.row == null ? new Target(row, target.kind) : target;
    }

    private void table(JsonObject table, List<JsonObject> outer, Result out) {
        List<JsonObject> functions = with(functions(table.get("functions")), outer);
        for (JsonObject pool : objects(table.get("pools"))) {
            Result result = pool(pool, functions);
            ResourceLocation row = row(pool);
            if (row == null) out.add(result);
            else {
                result.amounts.forEach((target, amount) -> out.add(inRow(target, row), amount));
                result.sometimes.forEach((target, why) -> out.never(inRow(target, row), why));
            }
        }
    }

    /** The row whose items are all there is in a pool. */
    @Nullable
    private ResourceLocation row(JsonObject pool) {
        // A table with a row of its own keeps all of its items.
        if (rows.items.isEmpty() || visited.stream().anyMatch(rows.tables::contains)) return null;
        Set<Item> all = new HashSet<>();
        for (JsonObject entry : objects(pool.get("entries"))) if (!items(entry, all)) return null;
        // A single item of a mob can by chance be one of them.
        if (all.size() < 2) return null;
        for (Map.Entry<ResourceLocation, Set<Item>> row : rows.items.entrySet()) if (row.getValue().containsAll(all)) return row.getKey();
        return null;
    }

    /** @return false if there is something else than items */
    private static boolean items(JsonObject entry, Set<Item> out) {
        for (JsonObject child : objects(entry.get("children"))) if (!items(child, out)) return false;
        switch (type(entry, "type")) {
            case "group", "sequence", "alternatives", "empty" -> {}
            case "item" -> LootTables.item(text(entry, "name")).ifPresent(out::add);
            case "tag" -> out.addAll(LootTables.tag(text(entry, "name")));
            case "loot_table" -> {
                if (!(entry.get("value") instanceof JsonObject inline)) return false;
                for (JsonObject pool : objects(inline.get("pools"))) for (JsonObject one : objects(pool.get("entries"))) if (!items(one, out)) return false;
            }
            default -> {
                List<JsonObject> known = DropSources.entries(entry);
                if (known.isEmpty()) return false;
                for (JsonObject one : known) if (!items(one, out)) return false;
            }
        }
        return true;
    }

    private Result pool(JsonObject pool, List<JsonObject> outer) {
        List<JsonObject> functions = with(functions(pool.get("functions")), outer);
        Pool math = new Pool(pool);
        Result roll = new Result();
        Map<Target, double[]> chances = new LinkedHashMap<>();
        Map<Target, Boolean> exact = new HashMap<>();
        boolean isOnce = math.rolls.exact && math.rolls.chances.length <= 2;
        Set<Target> seen = new HashSet<>();
        for (int i = 0; i < math.leaves.size(); i++) {
            double drawn = math.drawn[i];
            Leaf leaf = math.leaves.get(i);
            Result given = leaf(leaf, functions);
            Pick own = leaf.item != null || type(leaf.entry, "type").equals("item") ? new Pick(pool, Math.round(drawn * 1e9)) : null;
            if (isOnce) given.targets().forEach(target -> pick(roll, seen, target, own == null ? given.picks.get(target) : own));
            given.sometimes.forEach(roll::never);
            given.amounts.forEach((target, amount) -> {
                double[] sum = chances.computeIfAbsent(target, key -> new double[amount.chances.length]);
                if (sum.length < amount.chances.length) chances.put(target, sum = Arrays.copyOf(sum, amount.chances.length));
                for (int n = 1; n < amount.chances.length; n++) sum[n] += drawn * amount.chances[n];
                exact.merge(target, amount.exact && (target.kind == null || !leaf.entry.has(DropSource.UNSURE)), Boolean::logicalAnd);
            });
        }
        chances.forEach((target, one) -> {
            double rest = 1;
            for (int n = 1; n < one.length; n++) rest -= one[n];
            one[0] = Math.max(0, rest);
            roll.amounts.put(target, new Amount(Chances.times(math.rolls.chances, one), exact.get(target) && math.rolls.exact && math.exact));
        });
        math.never.forEach(one -> {
            Set<Target> targets = new LinkedHashSet<>();
            mentioned(one.entry, targets, 0);
            Pick own = isSingle(one.entry) ? new Pick(pool, -weight(one.entry)) : null;
            for (Target target : targets) {
                roll.never(target, one.why);
                if (isOnce) pick(roll, seen, target, own);
            }
        });
        return roll.after(math.condition);
    }

    private static void pick(Result roll, Set<Target> seen, Target target, @Nullable Pick pick) {
        if (!seen.add(target)) roll.picks.remove(target);
        else if (pick != null) roll.picks.put(target, pick);
    }

    /** Does an entry give one item at a time. A tag that is not expanded gives all of them. */
    private static boolean isSingle(JsonObject entry) {
        return type(entry, "type").equals("item") || type(entry, "type").equals("tag") && entry.has("expand") && entry.get("expand").getAsBoolean();
    }

    private static int weight(JsonObject entry) {
        return Math.max(0, entry.has("weight") ? entry.get("weight").getAsInt() : 1);
    }

    /** An entry that can't be drawn. */
    private record Never(JsonObject entry, @Nullable Why why) {}

    /** The entries of one pool with the chance for each of them to be drawn in a roll. */
    private final class Pool {
        final Chance condition;
        final Amount rolls;
        final List<Leaf> leaves = new ArrayList<>();
        final double[] drawn;
        /** Entries that can't be drawn in a usual kill. */
        final List<Never> never = new ArrayList<>();
        boolean exact = true;

        Pool(JsonObject pool) {
            condition = all(pool.get("conditions"));
            rolls = number(pool.get("rolls"));
            List<List<Scene>> entries = new ArrayList<>();
            for (JsonObject entry : objects(pool.get("entries"))) entries.add(expand(entry));
            Map<Leaf, Integer> places = new IdentityHashMap<>();
            for (List<Scene> scenes : entries) for (Scene scene : scenes) for (Leaf leaf : scene.leaves) {
                if (places.putIfAbsent(leaf, leaves.size()) == null) leaves.add(leaf);
            }
            drawn = new double[leaves.size()];
            for (int i = 0; i < entries.size(); i++) {
                Map<Integer, Double> others = weights(entries, i);
                for (Scene scene : entries.get(i)) {
                    int own = scene.leaves.stream().mapToInt(Leaf::weight).sum();
                    if (own == 0) continue;
                    double share = 0;
                    for (Map.Entry<Integer, Double> other : others.entrySet()) share += other.getValue() / (own + other.getKey());
                    for (Leaf leaf : scene.leaves) drawn[places.get(leaf)] += scene.p * share * leaf.weight;
                }
            }
        }

        /** How heavy all entries but one are together. Every entry decides for itself whether it takes part. */
        private Map<Integer, Double> weights(List<List<Scene>> entries, int without) {
            Map<Integer, Double> sums = Map.of(0, 1.0);
            for (int i = 0; i < entries.size(); i++) {
                if (i == without) continue;
                Map<Integer, Double> next = new HashMap<>();
                for (Scene scene : entries.get(i)) {
                    int own = scene.leaves.stream().mapToInt(Leaf::weight).sum();
                    sums.forEach((sum, p) -> next.merge(sum + own, p * scene.p, Double::sum));
                }
                sums = next;
            }
            return sums;
        }

        /** Everything that can become of an entry, without what can never happen. */
        private List<Scene> expand(JsonObject entry) {
            Chance condition = all(entry.get("conditions"));
            exact &= condition.exact;
            if (condition.isNever()) {
                never.add(new Never(entry, condition.why));
                return List.of(new Scene(1, false, List.of()));
            }
            List<Scene> scenes = new ArrayList<>();
            for (Scene scene : inside(entry)) scenes.add(new Scene(scene.p * condition.p, scene.worked, scene.leaves));
            if (condition.p < 1) scenes.add(new Scene(1 - condition.p, false, List.of()));
            return scenes;
        }

        private List<Scene> inside(JsonObject entry) {
            String type = type(entry, "type");
            List<JsonObject> children = objects(entry.get("children"));
            switch (type) {
                case "group", "sequence", "alternatives" -> {
                    if (children.size() == 1) return expand(children.getFirst());
                    boolean stopsAt = type.equals("alternatives");
                    List<Scene> open = List.of(new Scene(1, !stopsAt, List.of())), done = new ArrayList<>();
                    for (JsonObject child : children) {
                        List<Scene> next = new ArrayList<>(), own = expand(child);
                        for (Scene before : open) for (Scene one : own) {
                            Scene both = new Scene(before.p * one.p, type.equals("group") || one.worked, with(before.leaves, one.leaves));
                            (!type.equals("group") && one.worked == stopsAt ? done : next).add(both);
                        }
                        open = next;
                        if (open.size() + done.size() > MOST_SCENES) {
                            exact = false;
                            break;
                        }
                    }
                    done.addAll(open);
                    return done;
                }
                default -> {
                    List<JsonObject> known = isOwn(type) ? List.of() : DropSources.entries(entry);
                    // A group of another mod stands for what is in it, one of them comes.
                    if (known.size() == 1 && List.of("group", "sequence", "alternatives").contains(type(known.getFirst(), "type"))) return expand(known.getFirst());
                    int weight = weight(entry);
                    if (!type.equals("tag") || !isSingle(entry)) return List.of(new Scene(1, true, List.of(new Leaf(entry, null, weight))));
                    return List.of(new Scene(1, true, LootTables.tag(text(entry, "name")).stream().map(item -> new Leaf(entry, item, weight)).toList()));
                }
            }
        }
    }

    private static boolean isOwn(String type) {
        return type.indexOf(':') < 0;
    }

    /** What an entry gives once it is drawn. */
    private Result leaf(Leaf leaf, List<JsonObject> outer) {
        Result result = new Result();
        List<JsonObject> functions = with(functions(leaf.entry.get("functions")), outer);
        // The game forgets the functions of the entry for the single items of a tag.
        if (leaf.item != null) item(leaf.item, outer, result);
        else switch (type(leaf.entry, "type")) {
            case "item" -> LootTables.item(text(leaf.entry, "name")).ifPresent(item -> item(item, functions, result));
            case "tag" -> LootTables.tag(text(leaf.entry, "name")).forEach(item -> item(item, functions, result));
            case "loot_table" -> {
                if (leaf.entry.get("value") instanceof JsonObject inline) table(inline, functions, result);
                else nested(ResourceLocation.parse(text(leaf.entry, "value")), functions, result);
            }
            case "empty", "dynamic" -> {}
            default -> DropSources.entries(leaf.entry).forEach(entry -> result.add(leaf(new Leaf(entry, null, 1), functions)));
        }
        return result;
    }

    private void item(Item item, List<JsonObject> functions, Result out) {
        Worked worked = new Worked(new ItemStack(item));
        functions.forEach(worked::apply);
        Map<Kind, double[]> kinds = new LinkedHashMap<>();
        double[] all = {0}, stacks = {0};
        for (Way way : worked.ways) {
            double[] count = way.stack.isEmpty() ? Chances.NOTHING : way.count;
            all = Chances.plus(all, count, way.p);
            stacks = Chances.plus(stacks, Chances.stacks(count, way.stack.getMaxStackSize()), way.p);
            if (!way.stack.isEmpty()) kinds.merge(Kind.of(way.stack), Chances.plus(new double[] {0}, count, way.p), (a, b) -> Chances.plus(a, b, 1));
        }
        kinds.forEach((kind, count) -> out.add(new Target(null, kind), new Amount(Chances.whole(count), worked.exact)));
        out.add(new Target(null, null), new Amount(Chances.whole(all), worked.exact));
        out.add(Target.STACKS, new Amount(Chances.whole(stacks), worked.exact));
    }

    /** Everything an entry names, for those that can't be drawn. */
    private void mentioned(JsonObject entry, Set<Target> out, int depth) {
        if (depth > 8) return;
        for (JsonObject child : objects(entry.get("children"))) mentioned(child, out, depth + 1);
        switch (type(entry, "type")) {
            case "item" -> LootTables.item(text(entry, "name")).ifPresent(item -> out.add(new Target(null, Kind.of(new ItemStack(item)))));
            case "tag" -> LootTables.tag(text(entry, "name")).forEach(item -> out.add(new Target(null, Kind.of(new ItemStack(item)))));
            case "loot_table" -> {
                ResourceLocation id = entry.get("value") instanceof JsonObject ? null : ResourceLocation.tryParse(text(entry, "value"));
                JsonObject table = id == null ? entry.getAsJsonObject("value") : tables.json(id);
                if (table == null) return;
                Set<Target> inner = new LinkedHashSet<>();
                for (JsonObject pool : objects(table.get("pools"))) for (JsonObject one : objects(pool.get("entries"))) mentioned(one, inner, depth + 1);
                boolean isRow = id != null && rows.tables.contains(id);
                inner.forEach(target -> out.add(isRow ? inRow(target, id) : target));
                if (isRow) out.add(new Target(id, null));
            }
            default -> {}
        }
    }

    // ------------------------------------------------------------ functions

    /** One of the things that can become of an item. @param p how likely it is */
    private record Way(double p, ItemStack stack, double[] count) {}

    /** An item on its way through the functions. */
    private final class Worked {
        private static final int MANY = 61;
        List<Way> ways;
        boolean exact = true;

        Worked(ItemStack stack) {
            ways = List.of(new Way(1, stack, Chances.ONE));
        }

        /** @param how called for everything it can be by now */
        private void change(Chance chance, Function<Way, List<Way>> how) {
            exact &= chance.exact;
            List<Way> all = new ArrayList<>();
            for (Way way : ways) {
                List<Way> changed = how.apply(way);
                if (chance.p >= 1 || changed.size() == 1 && changed.getFirst().equals(way)) {
                    all.addAll(changed);
                    continue;
                }
                changed.forEach(one -> all.add(new Way(one.p * chance.p, one.stack, one.count)));
                all.add(new Way(way.p * (1 - chance.p), way.stack, way.count));
            }
            ways = all;
        }

        private void count(Chance chance, UnaryOperator<double[]> how) {
            exact &= chance.exact;
            ways = ways.stream().map(way -> new Way(way.p, way.stack, Chances.either(chance.p, how.apply(way.count), way.count))).toList();
        }

        void apply(JsonObject function) {
            String full = text(function, "function"), name = type(function, "function");
            if (full.isEmpty() && function.has("functions")) name = "sequence";
            if (KEEPS.contains(name) || DropSources.keepsItem(full)) return;
            Chance chance = all(function.get("conditions"));
            if (chance.isNever()) return;
            switch (name) {
                case "set_count" -> {
                    Amount number = number(function.get("count"));
                    boolean adds = function.has("add") && function.get("add").getAsBoolean();
                    count(chance, count -> adds ? Chances.sum(count, number.chances) : number.chances);
                    exact &= number.exact;
                }
                case "limit_count" -> {
                    JsonElement limit = function.get("limit");
                    Amount min = limit instanceof JsonObject both ? both.has("min") ? number(both.get("min")) : null : number(limit), max = limit instanceof JsonObject both ? both.has("max") ? number(both.get("max")) : null : number(limit);
                    int low = min == null ? 0 : min.chances.length - 1, high = max == null ? Integer.MAX_VALUE : max.chances.length - 1;
                    count(chance, count -> Chances.clamp(count, low, high));
                    exact &= (min == null || isFixed(min)) && (max == null || isFixed(max));
                }
                case "set_item" -> {
                    Optional<Item> item = LootTables.item(text(function, "item"));
                    if (item.isEmpty()) exact = false;
                    else change(chance, way -> List.of(new Way(way.p, way.stack.transmuteCopy(item.get()), way.count)));
                }
                case "enchant_with_levels", "enchant_randomly", "set_enchantments" -> {
                    boolean isSingle = !name.equals("set_enchantments");
                    if (ways.stream().anyMatch(way -> way.stack.is(Items.BOOK))) change(chance, way -> !way.stack.is(Items.BOOK) ? List.of(way) : List.of(new Way(way.p, new ItemStack(Items.ENCHANTED_BOOK), isSingle ? single(way.count) : way.count)));
                }
                // An empty map if there is no such structure nearby. Looking for it would take seconds.
                case "exploration_map" -> {
                    if (ways.stream().anyMatch(way -> way.stack.is(Items.MAP))) {
                        change(chance, way -> !way.stack.is(Items.MAP) ? List.of(way) : List.of(new Way(way.p, way.stack.transmuteCopy(Items.FILLED_MAP), single(way.count))));
                        exact = false;
                    }
                }
                case "furnace_smelt" -> change(chance, way -> List.of(new Way(way.p, context.getLevel().getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(way.stack), context.getLevel())
                        .map(recipe -> recipe.value().getResultItem(context.getLevel().registryAccess()).copyWithCount(1)).filter(result -> !result.isEmpty()).orElse(way.stack), way.count)));
                case "sequence" -> functions(function.get("functions")).forEach(this::apply);
                case "reference" -> {
                    List<JsonObject> functions = tables.encoded(Registries.ITEM_MODIFIER, text(function, "name"), LootItemFunctions.ROOT_CODEC).map(LootMath::functions).orElse(null);
                    if (functions == null || chance.p < 1 || !chance.exact) exact = false;
                    else functions.forEach(this::apply);
                }
                default -> {
                    if (DropSources.canBeListed(full)) list(function, chance);
                    else if (!SHOWN.contains(name)) exact = false;
                    else if (chance.p >= 1 && chance.exact) ways = ways.stream().map(way -> new Way(way.p, show(function, way.stack), way.count)).toList();
                }
            }
        }

        private static double[] single(double[] count) {
            return Chances.clamp(count, 0, 1);
        }

        private ItemStack show(JsonObject function, ItemStack stack) {
            try {
                return real(function).apply(stack.copy(), context);
            } catch (RuntimeException e) {
                return stack; // Then it is shown without, the chance stays true.
            }
        }

        private LootItemFunction real(JsonObject function) {
            return LootItemFunctions.ROOT_CODEC.parse(tables.ops(), function).getOrThrow();
        }

        /** Asks the function itself for everything it can give. */
        private void list(JsonObject function, Chance chance) {
            JsonObject always = function.deepCopy();
            always.remove("conditions");
            try {
                LootItemFunction real = real(always);
                change(chance, way -> {
                    // A number nobody would ever choose shows whether the number stays.
                    List<EveryRoll.Way<ItemStack>> all = EveryRoll.of(random -> real.apply(way.stack.copyWithCount(MANY), new LootContext.Builder(now.params).withOptionalRandomSource(random).create(Optional.empty()))).orElse(null);
                    if (all == null) {
                        exact = false;
                        return List.of(way);
                    }
                    return all.stream().map(one -> new Way(way.p * one.p(), one.result().copyWithCount(1), one.result().isEmpty() ? Chances.NOTHING : one.result().getCount() == MANY ? way.count : Chances.either(Chances.atLeastOne(way.count), Chances.exactly(one.result().getCount()), Chances.NOTHING))).toList();
                });
            } catch (RuntimeException e) {
                exact = false;
            }
        }

        private static boolean isFixed(Amount number) {
            return number.exact && number.chances[number.chances.length - 1] >= 1;
        }
    }

    // ------------------------------------------------------------ conditions and numbers

    Chance all(@Nullable JsonElement conditions) {
        Chance all = Chance.ALWAYS;
        for (JsonObject condition : objects(conditions)) all = all.and(chance(condition));
        return all;
    }

    private Chance chance(JsonObject condition) {
        String full = text(condition, "condition");
        if (full.equals(TABLE_ID)) return (tables.exists(root) ? root.toString() : NO_TABLE).equals(text(condition, "loot_table_id")) ? Chance.ALWAYS : Chance.NEVER;
        return switch (type(condition, "condition")) {
            // A kill by a player, without an explosion and without an enchanted tool
            case "killed_by_player" -> now.isChest ? Chance.NEVER : Chance.ALWAYS;
            case "survives_explosion" -> Chance.ALWAYS;
            case "random_chance" -> share(condition.get("chance"));
            case "random_chance_with_enchanted_bonus" -> new Chance(Math.clamp(condition.get("unenchanted_chance").getAsDouble(), 0, 1), true);
            case "table_bonus" -> condition.get("chances") instanceof JsonArray list && !list.isEmpty() ? new Chance(Math.clamp(list.get(0).getAsDouble(), 0, 1), true) : Chance.UNKNOWN;
            case "inverted" -> {
                if (!(condition.get("term") instanceof JsonObject term)) yield Chance.UNKNOWN;
                Chance not = chance(term).not();
                yield not.isNever() && type(term, "condition").equals("location_check") ? Chance.never(Why.PLACE) : not;
            }
            case "all_of" -> all(condition.get("terms"));
            case "any_of" -> {
                Chance none = Chance.ALWAYS;
                boolean sure = false;
                Why why = null;
                for (JsonObject term : objects(condition.get("terms"))) {
                    Chance one = chance(term);
                    sure |= one.exact && one.p >= 1;
                    if (one.isNever() && one.why != null) why = why == null ? one.why : why.or(one.why);
                    none = one.exact ? none.and(one.not()) : new Chance(none.p, false);
                }
                Chance any = sure ? Chance.ALWAYS : none.exact ? none.not() : Chance.UNKNOWN;
                yield any.isNever() && why != null ? Chance.never(why) : any;
            }
            case "reference" -> tables.encoded(Registries.PREDICATE, text(condition, "name"), LootItemCondition.DIRECT_CODEC).map(one -> chance(one.getAsJsonObject())).orElse(Chance.UNKNOWN);
            // The game decides these itself. They say something about the mob or the player, and both are as usual here.
            case "entity_properties" -> entity(condition);
            case "damage_source_properties", "entity_scores", "match_tool", "block_state_property", "enchantment_active_check" -> game(condition, why(condition));
            case "location_check" -> condition.get("predicate") instanceof JsonObject predicate ? place(predicate, condition) : Chance.ALWAYS;
            // Time and weather are others at every kill, and nobody knows what conditions of other mods do.
            case "time_check", "weather_check", "value_check" -> Chance.UNKNOWN;
            default -> other(condition);
        };
    }

    /** A condition of another mod, if somebody here knows that mod. */
    private Chance other(JsonObject condition) {
        DropSource.Decides known = DropSources.decides(condition);
        if (known == null) return DropSources.condition(condition).map(this::chance).orElse(Chance.UNKNOWN);
        asksPlace = true;
        asksLevel |= known.needsLevel();
        if (here == null || known.needsWorldTier() && here.worldTier().isEmpty()) return Chance.UNKNOWN;
        // Animals never have one.
        if (known.needsLevel() && here.mobLevel().isEmpty()) return Chance.never(Why.CONDITIONS);
        return game(condition, known.why());
    }

    private Chance game(JsonObject condition, Why why) {
        try {
            LootItemCondition real = LootItemCondition.DIRECT_CODEC.parse(tables.ops(), condition).getOrThrow();
            boolean fits = real.test(context);
            // What only some of the mobs fulfil has no number for all of them.
            if (type(condition, "condition").equals("entity_properties") && type(condition, "entity").equals("this") && (isAnybody || others.stream().anyMatch(other -> real.test(other) != fits))) return Chance.UNKNOWN;
            return fits ? Chance.ALWAYS : Chance.never(why);
        } catch (RuntimeException e) {
            return Chance.UNKNOWN;
        }
    }

    private Chance entity(JsonObject condition) {
        if (!(condition.get("predicate") instanceof JsonObject predicate)) return game(condition, Why.CONDITIONS);
        if (predicate.has("stepping_on") || predicate.has("movement_affected_by")) return Chance.UNKNOWN;
        if (!predicate.has("location")) return game(condition, why(condition));
        // The mob stands where the player is who asks. Nobody knows where the one stands who kills it.
        if (!type(condition, "entity").equals("this") || !(predicate.get("location") instanceof JsonObject place)) return Chance.UNKNOWN;
        JsonObject rest = condition.deepCopy();
        rest.getAsJsonObject("predicate").remove("location");
        return game(rest, Why.CONDITIONS).and(place(place));
    }

    /** What the game wants to have instead of a kill by a player. */
    private static Why why(JsonObject condition) {
        if (!(condition.get("predicate") instanceof JsonObject predicate)) return Why.CONDITIONS;
        if (type(condition, "condition").equals("entity_properties")) return type(condition, "entity").contains("attacker") || type(condition, "entity").contains("killer") ? killer(predicate) : isCaptain(predicate) ? Why.CAPTAIN : Why.CONDITIONS;
        for (JsonObject tag : objects(predicate.get("tags"))) if (type(tag, "id").equals("is_lightning") && tag.has("expected") && tag.get("expected").getAsBoolean()) return new Why(Why.Kind.LIGHTNING, List.of());
        for (String by : List.of("source_entity", "direct_entity")) if (predicate.get(by) instanceof JsonObject who) return killer(who);
        return Why.CONDITIONS;
    }

    private static boolean isCaptain(JsonObject mob) {
        return mob.get("type_specific") instanceof JsonObject specific && type(specific, "type").equals("raider") && specific.has("is_captain") && specific.get("is_captain").getAsBoolean();
    }

    /** A variant stands behind the id, like {@code minecraft:frog/warm}. */
    private static Why killer(JsonObject who) {
        // A player is the usual case.
        if (!who.has("type") || who.get("type").isJsonPrimitive() && who.get("type").getAsString().equals("minecraft:player")) return Why.CONDITIONS;
        String variant = who.get("type_specific") instanceof JsonObject specific ? type(specific, "variant") : "";
        List<String> names = new ArrayList<>();
        if (who.get("type") instanceof JsonArray several) several.forEach(one -> names.add(one.getAsString()));
        else names.add(who.get("type").getAsString());
        return new Why(Why.Kind.KILLER, names.stream().map(name -> variant.isEmpty() ? name : name + "/" + variant).toList());
    }

    /** What a place is asked for, the others need the very spot where the mob dies. */
    private static final List<String> PLACE = List.of("dimension", "structures", "biomes", "position");

    /** @param predicate a location predicate of the game */
    Chance place(JsonObject predicate) {
        return place(predicate, new JsonObject());
    }

    /** @param offset may have the fields {@code offsetX} and so on */
    private Chance place(JsonObject predicate, JsonObject offset) {
        if (PLACE.stream().anyMatch(predicate::has)) asksPlace = true;
        if (here == null || !here.isExact()) return Chance.UNKNOWN;
        for (String key : PLACE) {
            if (!predicate.has(key)) continue;
            JsonObject one = new JsonObject(), only = new JsonObject();
            only.add(key, predicate.get(key));
            one.addProperty("condition", "minecraft:location_check");
            for (String axis : List.of("offsetX", "offsetY", "offsetZ")) if (offset.has(axis)) one.add(axis, offset.get(axis));
            one.add("predicate", only);
            Chance fits = game(one, where(key, predicate.get(key)));
            if (fits.isNever() || !fits.exact) return fits;
        }
        return PLACE.containsAll(predicate.keySet()) ? Chance.ALWAYS : Chance.UNKNOWN;
    }

    private static Why where(String key, JsonElement value) {
        if (key.equals("position")) return Why.PLACE;
        List<String> names = new ArrayList<>();
        if (value instanceof JsonArray several) several.forEach(one -> names.add(one.getAsString()));
        else names.add(value.getAsString());
        return new Why(switch (key) {
            case "dimension" -> Why.Kind.DIMENSION;
            case "biomes" -> Why.Kind.BIOME;
            default -> Why.Kind.STRUCTURE;
        }, List.copyOf(names));
    }

    /** A chance can also be rolled, then it is as good as the middle. */
    private static Chance share(@Nullable JsonElement chance) {
        if (chance == null) return Chance.UNKNOWN;
        if (chance.isJsonPrimitive()) return new Chance(Math.clamp(chance.getAsDouble(), 0, 1), true);
        JsonObject number = chance.getAsJsonObject();
        return switch (number.has("type") ? type(number, "type") : "uniform") {
            case "constant" -> share(number.get("value"));
            case "uniform" -> {
                Chance min = share(number.get("min")), max = share(number.get("max"));
                yield min.exact && max.exact && number.get("min").isJsonPrimitive() && number.get("max").isJsonPrimitive() ? new Chance((min.p + max.p) / 2, true) : Chance.UNKNOWN;
            }
            default -> Chance.UNKNOWN;
        };
    }

    /** What the game rolls for a whole number. */
    private static Amount number(@Nullable JsonElement number) {
        if (number == null) return Amount.NOTHING;
        if (number.isJsonPrimitive()) return new Amount(Chances.exactly(Math.round(number.getAsFloat())), true);
        JsonObject object = number.getAsJsonObject();
        JsonElement a, b;
        switch (object.has("type") ? type(object, "type") : "uniform") {
            case "constant" -> {
                return number(object.get("value"));
            }
            case "uniform" -> {
                a = fixed(object.get("min"));
                b = fixed(object.get("max"));
                if (a != null && b != null) return new Amount(Chances.between(Math.round(a.getAsFloat()), Math.round(b.getAsFloat())), true);
            }
            case "binomial" -> {
                a = fixed(object.get("n"));
                b = fixed(object.get("p"));
                if (a != null && b != null) return new Amount(Chances.times(Chances.exactly(Math.round(a.getAsFloat())), Chances.either(b.getAsDouble(), Chances.ONE, Chances.NOTHING)), true);
            }
            default -> {}
        }
        return new Amount(Chances.ONE, false);
    }

    @Nullable
    private static JsonElement fixed(@Nullable JsonElement number) {
        if (number instanceof JsonObject object && type(object, "type").equals("constant")) number = object.get("value");
        return number != null && number.isJsonPrimitive() ? number : null;
    }

    // ------------------------------------------------------------ for the view of loot tables

    /** Every entry of a table on its own, in the order of the file. */
    List<Drawn> entries() {
        List<Drawn> all = new ArrayList<>();
        JsonObject json = tables.json(root);
        if (json == null) return all;
        for (JsonObject part : objects(json.get("pools"))) {
            Pool pool = new Pool(part);
            for (int i = 0; i < pool.leaves.size(); i++) {
                Leaf leaf = pool.leaves.get(i);
                double drawn = Chances.atLeastOne(Chances.times(pool.rolls.chances, new double[] {1 - pool.drawn[i], pool.drawn[i]})) * pool.condition.p;
                all.add(new Drawn(leaf.entry, shown(leaf), leaf.weight, pool.exact && pool.rolls.exact && pool.condition.exact ? Optional.of(drawn) : Optional.empty()));
            }
            for (Never one : pool.never) all.add(new Drawn(one.entry, shown(new Leaf(one.entry, null, 1)), one.entry.has("weight") ? one.entry.get("weight").getAsInt() : 1, Optional.empty()));
        }
        return all;
    }

    /** With what its own functions always do to it. */
    private ItemStack shown(Leaf leaf) {
        if (leaf.item != null) return new ItemStack(leaf.item);
        Optional<Item> item = type(leaf.entry, "type").equals("item") ? LootTables.item(text(leaf.entry, "name")) : Optional.empty();
        if (item.isEmpty()) return ItemStack.EMPTY;
        Worked worked = new Worked(new ItemStack(item.get()));
        functions(leaf.entry.get("functions")).forEach(worked::apply);
        return worked.ways.getFirst().stack;
    }

    // ------------------------------------------------------------ JSON

    /** The name without "minecraft:", and the whole name for everything else. */
    static String type(JsonObject object, String key) {
        String type = text(object, key);
        return type.startsWith("minecraft:") ? type.substring(10) : type;
    }

    static String text(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
    }

    static List<JsonObject> objects(@Nullable JsonElement element) {
        List<JsonObject> all = new ArrayList<>();
        if (element instanceof JsonArray array) for (JsonElement one : array) if (one instanceof JsonObject object) all.add(object);
        return all;
    }

    /** Functions can also be a list inside of the list. */
    private static List<JsonObject> functions(@Nullable JsonElement element) {
        List<JsonObject> all = new ArrayList<>();
        if (element instanceof JsonArray array) for (JsonElement one : array) all.addAll(functions(one));
        if (element instanceof JsonObject object) all.add(object);
        return all;
    }

    private static <T> List<T> with(List<T> first, Collection<T> then) {
        if (then.isEmpty()) return first;
        List<T> both = new ArrayList<>(first);
        both.addAll(then);
        return both;
    }
}
