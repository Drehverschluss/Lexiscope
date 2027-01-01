package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.MobTags;
import com.drehverschluss.lexiscope.codex.Variants;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.MobEntry.ExtraDrop;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.LootMath.Amount;
import com.drehverschluss.lexiscope.drops.LootMath.Chance;
import com.drehverschluss.lexiscope.drops.LootMath.Kind;
import com.drehverschluss.lexiscope.drops.LootMath.Result;
import com.drehverschluss.lexiscope.drops.LootMath.Target;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.platform.Services;
import com.google.gson.JsonElement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * What every mob drops. Made anew at the start and after {@code /reload}, then it reads all loot tables and recipes a little in every tick, so that the server never
 * waits for it. Nothing is rolled.
 */
public final class DropBook {
    private final MinecraftServer server;
    private final DropFiles.Loaded files;
    private final LootTables tables;
    private final Recipes recipes;
    private final Set<ResourceLocation> rowTables;
    /** Mobs that start with a table, and mobs that give an item without one. */
    private final Map<ResourceLocation, Set<EntityType<?>>> owners = new HashMap<>();
    private final Map<Item, Set<EntityType<?>>> extras = new HashMap<>();
    private final Queue<CodexMob> waiting;
    private final int bosses;
    /** Without a place. */
    private final Map<ResourceLocation, Drops> known = new HashMap<>();
    /** The same at every place. */
    private final Map<ResourceLocation, List<Equipment.Piece>> equipment = new HashMap<>();
    private boolean isRead;
    private long spent;

    public DropBook(MinecraftServer server, Codex codex) {
        long start = System.nanoTime();
        this.server = server;
        files = DropFiles.current();
        tables = new LootTables(server);
        recipes = new Recipes(server.getRecipeManager(), server.registryAccess());
        rowTables = files.rows().stream().map(row -> row.content().table()).collect(Collectors.toUnmodifiableSet());
        waiting = new ArrayDeque<>(codex.mobs().stream().filter(CodexMob::isBoss).toList());
        bosses = waiting.size();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) owner(type.getDefaultLootTable().location(), type);
        for (CodexMob mob : codex.mobs()) {
            sources(mob).forEach(source -> owner(source.getValue(), mob.type()));
            mob.files().map(EntryFiles.Merged::entry).ifPresent(entry -> {
                entry.lootTables().orElse(List.of()).forEach(table -> owner(table, mob.type()));
                entry.extraDrops().orElse(List.of()).forEach(drop -> BuiltInRegistries.ITEM.getOptional(drop.item()).ifPresent(item -> extras.computeIfAbsent(item, key -> new HashSet<>()).add(mob.type())));
            });
        }
        spent = System.nanoTime() - start;
    }

    private void owner(ResourceLocation table, EntityType<?> mob) {
        owners.computeIfAbsent(table, key -> new HashSet<>()).add(mob);
    }

    // ------------------------------------------------------------ a little in every tick

    /** @param nanos how long it may take, the last step can take a little longer */
    public void work(long nanos) {
        if (isReady()) return;
        long start = System.nanoTime();
        while (System.nanoTime() - start < nanos && step()) {}
        spent += System.nanoTime() - start;
        if (isReady()) Constants.LOG.info("Lexiscope: the drops of {} bosses out of {} loot tables in {} ms, spread over many ticks", bosses, tables.ids().size(), spent / 1_000_000);
    }

    private boolean step() {
        if (!isRead) {
            if (!tables.readNext() && !recipes.readNext()) isRead = true;
            return true;
        }
        CodexMob mob = waiting.poll();
        if (mob != null) of(mob);
        return mob != null;
    }

    public boolean isReady() {
        return isRead && waiting.isEmpty();
    }

    /** Everything at once, for whoever can't wait. */
    public void finish() {
        work(Long.MAX_VALUE);
    }

    /** Without a place, so whatever depends on it has no number. Empty until all tables are read. */
    public Optional<Drops> of(CodexMob mob) {
        return of(mob, null);
    }

    /** @param here where the player is who asks. Does not matter for bosses */
    public Optional<Drops> of(CodexMob mob, @Nullable Here here) {
        if (!isRead) return Optional.empty();
        Drops drops = known.get(mob.id());
        if (drops == null) known.put(mob.id(), drops = calculate(mob, null));
        return Optional.of(here == null || mob.isBoss() || !drops.asksPlace() ? drops : calculate(mob, here));
    }

    // ------------------------------------------------------------ one mob

    /** @param conditions when the table is rolled, null for always */
    private record Part(Drops.Use use, @Nullable JsonElement conditions) {}

    private List<Map.Entry<DropFiles.Named<DropFiles.Source>, ResourceLocation>> sources(CodexMob mob) {
        List<Map.Entry<DropFiles.Named<DropFiles.Source>, ResourceLocation>> all = new ArrayList<>();
        for (DropFiles.Named<DropFiles.Source> source : files.sources()) {
            if (source.content().entities().stream().noneMatch(one -> MobTags.fits(mob.type(), one))) continue;
            all.add(Map.entry(source, mob.miniboss() ? source.content().minibossTable().orElse(source.content().table()) : source.content().table()));
        }
        return all;
    }

    /** The mob in memory, in all its sizes and colors, at the place of whoever asks. */
    private <T> T with(CodexMob mob, @Nullable Here here, T otherwise, BiFunction<List<Variants>, ServerLevel, T> use) {
        ServerLevel level = here == null ? server.overworld() : here.level();
        List<Variants> bodies = Variants.of(mob.type(), level);
        if (bodies.isEmpty()) return otherwise;
        try {
            bodies.forEach(body -> body.mob().moveTo(here == null ? level.getSharedSpawnPos() : here.place(), 0, 0));
            return use.apply(bodies, level);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Lexiscope: no drops for {}, something throws an error", mob.id(), e);
            return otherwise;
        } finally {
            bodies.forEach(body -> Codex.discard(body.mob()));
        }
    }

    private Drops calculate(CodexMob mob, @Nullable Here here) {
        return with(mob, here, Drops.NOTHING, (bodies, level) -> new Calculation(mob, here, bodies, level).run());
    }

    /** As if a player had just killed it with an empty hand. */
    private static LootContext context(ServerLevel level, Mob mob) {
        ServerPlayer player = Services.PLATFORM.nobody(level);
        return new LootContext.Builder(new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob).withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(player)).withParameter(LootContextParams.ATTACKING_ENTITY, player)
                .withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, player).withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player).create(LootContextParamSets.ENTITY)).create(Optional.empty());
    }

    /** All the work for one mob at one place. */
    private final class Calculation {
        private final CodexMob mob;
        @Nullable
        private final Here here;
        private final List<Variants> bodies;
        private final ServerLevel level;
        private final List<Drops.Use> uses = new ArrayList<>();
        private final Map<Target, Integer> first = new HashMap<>();
        private final Map<Target, String> notes = new HashMap<>();
        private final Map<Target, Drops.Worn> worn = new HashMap<>();
        private final List<Part> parts = new ArrayList<>();
        private boolean asksPlace;

        Calculation(CodexMob mob, @Nullable Here here, List<Variants> bodies, ServerLevel level) {
            this.mob = mob;
            this.here = here;
            this.bodies = bodies;
            this.level = level;
        }

        private LootMath math(ResourceLocation table, LootContext context) {
            return new LootMath(tables, context, table, rowTables, here);
        }

        private int use(Drops.Use use) {
            int known = uses.indexOf(use);
            if (known >= 0) return known;
            uses.add(use);
            return uses.size() - 1;
        }

        Drops run() {
            // Whatever a special entry stands for drops its own things, nobody can name them here.
            List<Result> results = mob.special().isPresent() ? List.of() : bodies.stream().map(this::roll).toList();
            Set<ResourceLocation> reached = reached(parts.stream().map(part -> part.use.table().orElseThrow()).toList());
            List<Drops.Line> lines = lines(results, reached);
            List<Drops.Row> rows = new ArrayList<>(tableRows(results, reached));

            LootContext context = context(level, bodies.getFirst().mob());
            LootMath places = math(mob.type().getDefaultLootTable().location(), context);
            RuleRows rules = new RuleRows(places, here, table -> {
                LootMath math = math(table, context);
                RuleRows.Rolled rolled = rolled(math.roll());
                asksPlace |= math.asksPlace();
                return rolled;
            });
            for (RuleRows.Made made : rules.of(mob, uses.size())) {
                uses.add(new Drops.Use(Optional.empty(), made.row().chance(), LootOrigin.RULE, made.file().toString()));
                rows.add(made.row());
            }
            asksPlace |= rules.asksPlace();
            rows.sort(Comparator.comparingInt(row -> row.look().order()));
            return new Drops(List.copyOf(lines), List.copyOf(rows), List.copyOf(uses), reached, asksPlace);
        }

        private RuleRows.Rolled rolled(Result result) {
            List<Drops.Item> items = new ArrayList<>();
            result.amounts.forEach((target, amount) -> {
                if (target.kind() != null && Chances.atLeastOne(amount.chances()) > 0) items.add(new Drops.Item(target.kind().stack(), chance(Optional.of(amount))));
            });
            Optional<Amount> all = result.amounts.entrySet().stream().filter(one -> one.getKey().kind() == null).map(Map.Entry::getValue).reduce(Amount::and);
            return new RuleRows.Rolled(chance(all), all.map(one -> Chances.amount(one.chances())).orElse(Range.of(1)), items);
        }

        /** Every table is a roll of its own, the same item in two of them adds up. */
        private Result roll(Variants body) {
            LootContext context = context(level, body.mob());
            ResourceLocation own = body.mob().getLootTable().location();
            List<Part> these = new ArrayList<>();
            List<ExtraDrop> extra = new ArrayList<>();
            List<String> extraFrom = new ArrayList<>();
            these.add(new Part(new Drops.Use(Optional.of(own), Optional.of(1.0), LootOrigin.OWN, ""), null));
            String file = mob.files().map(merged -> String.join(", ", merged.files().stream().map(ResourceLocation::toString).toList())).orElse("");
            mob.files().flatMap(merged -> merged.entry().lootTables()).orElse(List.of()).forEach(table -> these.add(new Part(new Drops.Use(Optional.of(table), Optional.of(1.0), LootOrigin.FILE, file), null)));
            sources(mob).forEach(source -> these.add(new Part(new Drops.Use(Optional.of(source.getValue()), Optional.of(1.0), LootOrigin.SOURCE, source.getKey().file().toString()), null)));
            mob.files().flatMap(merged -> merged.entry().extraDrops()).orElse(List.of()).forEach(drop -> {
                extra.add(drop);
                extraFrom.add(file);
            });
            LootMath ownMath = math(own, context);
            for (DropSource source : DropSources.all()) DropSources.ask(source, one -> {
                one.collect(server, mob, new DropSource.Out() {
                    @Override
                    public void table(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from) {
                        Chance chance = ownMath.all(conditions);
                        // Most modifiers are for other mobs. Only what depends on the kill or the place is worth a word.
                        if (chance.isNever() && (chance.why() == null || chance.why().kind() == Why.Kind.CONDITIONS)) return;
                        these.add(new Part(new Drops.Use(Optional.of(table), chance.exact() ? Optional.of(chance.p()) : Optional.empty(), origin, from), conditions));
                    }

                    @Override
                    public void item(ExtraDrop drop, String from) {
                        extra.add(drop);
                        extraFrom.add(from);
                    }
                });
                return true;
            }, false);

            Result all = new Result();
            for (Part part : these) {
                LootMath math = math(part.use.table().orElseThrow(), context);
                Result one = math.roll().after(ownMath.all(part.conditions));
                int use = use(part.use);
                one.amounts.keySet().forEach(target -> first.putIfAbsent(target, use));
                one.sometimes.keySet().forEach(target -> first.putIfAbsent(target, use));
                all.add(one);
                asksPlace |= math.asksPlace();
            }
            asksPlace |= ownMath.asksPlace();
            these.stream().filter(part -> !parts.contains(part)).forEach(parts::add);
            for (int i = 0; i < extra.size(); i++) {
                ExtraDrop drop = extra.get(i);
                Optional<Item> item = BuiltInRegistries.ITEM.getOptional(drop.item());
                if (item.isEmpty()) continue;
                Target target = new Target(null, Kind.of(new ItemStack(item.get())));
                double[] amount = Chances.between((int) Math.round(drop.count().min()), (int) Math.round(drop.count().max()));
                Result one = new Result();
                if (drop.chance() > 0) one.add(target, new Amount(Chances.either(drop.chance(), amount, Chances.NOTHING), true));
                else one.never(target, null);
                all.add(one);
                drop.equipment().ifPresent(how -> worn.put(target, how == ExtraDrop.Equipped.ALWAYS ? Drops.Worn.ALWAYS : Equipable.get(target.kind().stack()) == null ? Drops.Worn.HELD : Drops.Worn.of(Equipable.get(target.kind().stack()).getEquipmentSlot())));
                first.putIfAbsent(target, use(new Drops.Use(Optional.empty(), Optional.of((double) drop.chance()), LootOrigin.EXTRA, extraFrom.get(i))));
                drop.note().ifPresent(note -> notes.put(target, note));
            }
            Set<ResourceLocation> named = extra.stream().map(ExtraDrop::item).collect(Collectors.toSet());
            for (Equipment.Piece piece : equipment.computeIfAbsent(mob.id(), id -> Equipment.of(body.mob()))) {
                Target target = new Target(null, piece.kind());
                // A file knows it better. And a guess must not take away the number of a loot table.
                if (named.contains(BuiltInRegistries.ITEM.getKey(piece.kind().item())) || piece.chance().isEmpty() && all.amounts.containsKey(target)) continue;
                Result one = new Result();
                if (piece.why().isPresent()) one.never(target, piece.why().get());
                else one.add(target, new Amount(Chances.either(piece.chance().orElse(0.5), Chances.ONE, Chances.NOTHING), piece.chance().isPresent()));
                all.add(one);
                worn.putIfAbsent(target, piece.worn());
                first.putIfAbsent(target, use(new Drops.Use(Optional.empty(), Optional.empty(), LootOrigin.EQUIPMENT, "")));
            }
            return all;
        }

        /** What all sizes and colors say together about one thing. */
        private record Together(Optional<Amount> amount, Optional<Why> why, List<String> variants) {}

        private Together together(List<Result> results, Target target) {
            List<Amount> amounts = new ArrayList<>();
            List<String> who = new ArrayList<>();
            Optional<Why> why = Optional.empty();
            for (int i = 0; i < results.size(); i++) {
                Amount amount = results.get(i).amounts.get(target);
                if (amount != null && Chances.atLeastOne(amount.chances()) > 0) {
                    amounts.add(amount);
                    who.add(bodies.get(i).label());
                } else if (why.isEmpty()) why = Optional.ofNullable(results.get(i).sometimes.get(target));
            }
            if (amounts.isEmpty()) return new Together(Optional.empty(), why, List.of());
            Amount one = amounts.stream().reduce(DropBook::both).orElseThrow();
            return new Together(Optional.of(one), Optional.empty(), who.size() == results.size() ? List.of() : List.copyOf(who));
        }

        /** What has to be the same for items that only come one at a time. */
        private record Pool(LootMath.Pick pick, Optional<Double> chance, Optional<Range> amount, Optional<Why> why, List<String> variants, String note) {}

        /** Null if it can come together with others. */
        @Nullable
        private static LootMath.Pick pick(List<Result> results, Target target) {
            List<LootMath.Pick> all = new ArrayList<>();
            for (Result result : results) if (result.amounts.containsKey(target) || result.sometimes.containsKey(target)) all.add(result.picks.get(target));
            return all.stream().distinct().count() == 1 ? all.getFirst() : null;
        }

        private List<Drops.Line> lines(List<Result> results, Set<ResourceLocation> reached) {
            Set<ResourceLocation> exclusive = exclusive(mob, reached, parts);
            Predicate<Item> elsewhere = item -> !exclusive.containsAll(tables.with(item)) || !Set.of(mob.type()).containsAll(extras.getOrDefault(item, Set.of()));
            List<Drops.Line> lines = new ArrayList<>();
            Map<Pool, Integer> pools = new HashMap<>();
            for (Target target : targets(results)) {
                if (target.row() != null || target.kind() == null) continue;
                Together all = together(results, target);
                if (all.amount.isEmpty() && all.why.isEmpty()) continue;
                Item item = target.kind().item();
                boolean only = !elsewhere.test(item) && !recipes.canBeMade(item, elsewhere);
                LootMath.Pick pick = pick(results, target);
                Pool same = new Pool(pick, chance(all.amount).map(chance -> Math.round(chance * 1e9) / 1e9), all.amount.map(one -> Chances.amount(one.chances())), all.why, all.variants, notes.getOrDefault(target, ""));
                int pool = pick == null ? 0 : pools.computeIfAbsent(same, key -> pools.size() + 1);
                // For a normal mob everything can be worth a look, a boss only shows what is special about it.
                lines.add(new Drops.Line(target.kind().stack(), chance(all.amount), all.amount.map(one -> Chances.amount(one.chances())).orElse(Range.of(1)), all.amount.map(one -> Chances.average(one.chances())).orElse(0.0), only,
                        only || !mob.isBoss() ? recipes.of(item) : Recipes.Uses.NONE, notes.getOrDefault(target, ""), first.getOrDefault(target, 0), all.why, all.variants, pool, worn.getOrDefault(target, Drops.Worn.NO)));
            }
            List<String> labels = bodies.stream().map(Variants::label).toList();
            lines.sort(Comparator.comparing((Drops.Line line) -> mob.isBoss() && !line.only()).thenComparing(line -> line.why().isPresent()).thenComparing(line -> -line.chance().orElse(-1.0))
                    .thenComparing(line -> labels.indexOf(line.variants().isEmpty() ? "" : line.variants().getFirst())).thenComparing(line -> BuiltInRegistries.ITEM.getKey(line.item().getItem())));
            return lines;
        }

        private static Set<Target> targets(List<Result> results) {
            Set<Target> targets = new LinkedHashSet<>();
            results.forEach(result -> targets.addAll(result.amounts.keySet()));
            results.forEach(result -> targets.addAll(result.sometimes.keySet()));
            return targets;
        }

        private List<Drops.Row> tableRows(List<Result> results, Set<ResourceLocation> reached) {
            List<Drops.Row> rows = new ArrayList<>();
            for (DropFiles.Named<DropFiles.Row> row : files.rows()) {
                ResourceLocation table = row.content().table();
                Target whole = new Target(table, null);
                Together total = together(results, whole);
                // If it is only for other mobs, nobody misses it here.
                Optional<Why> why = total.why.filter(one -> one.kind() != Why.Kind.CONDITIONS);
                // A row whose table is missing is only there for whoever looks at the loot tables.
                boolean isMissing = total.amount.isEmpty() && total.why.isEmpty() && reached.contains(table) && !tables.exists(table);
                if (total.amount.isEmpty() && why.isEmpty() && !isMissing) continue;
                List<Drops.Item> items = new ArrayList<>();
                for (Target target : targets(results)) {
                    if (!table.equals(target.row()) || target.kind() == null) continue;
                    Together one = together(results, target);
                    if (one.amount.isPresent() || why.isPresent()) items.add(new Drops.Item(target.kind().stack(), chance(one.amount)));
                }
                rows.add(new Drops.Row(row.content().look(), row.file(), Optional.of(table), chance(total.amount), total.amount.map(one -> Chances.amount(one.chances())).orElse(Range.of(why.isPresent() ? 1 : 0)), List.copyOf(items),
                        isMissing ? place(table, parts) : first.getOrDefault(whole, 0), why));
            }
            return rows;
        }
    }

    /** Two sizes of the same mob. Only if both are the same there is a number. */
    private static Amount both(Amount a, Amount b) {
        boolean isSame = a.chances().length == b.chances().length;
        for (int i = 0; isSame && i < a.chances().length; i++) isSame = Math.abs(a.chances()[i] - b.chances()[i]) < 1e-9;
        return isSame ? new Amount(a.chances(), a.exact() && b.exact()) : new Amount(Chances.either(0.5, a.chances(), b.chances()), false);
    }

    /** The first of the tables that leads to this one. */
    private int place(ResourceLocation table, List<Part> parts) {
        for (int i = 0; i < parts.size(); i++) if (reached(List.of(parts.get(i).use.table().orElseThrow())).contains(table)) return i;
        return 0;
    }

    private static Optional<Double> chance(Optional<Amount> amount) {
        return amount.filter(Amount::exact).map(one -> Chances.atLeastOne(one.chances()));
    }

    /** All tables that are rolled because of these, also through others. */
    private Set<ResourceLocation> reached(List<ResourceLocation> roots) {
        Set<ResourceLocation> all = new LinkedHashSet<>();
        Queue<ResourceLocation> open = new ArrayDeque<>(roots);
        for (ResourceLocation one; (one = open.poll()) != null; ) if (all.add(one)) open.addAll(tables.links(one));
        return Collections.unmodifiableSet(all);
    }

    /** Those of them that no other mob and nothing else uses. */
    private Set<ResourceLocation> exclusive(CodexMob mob, Set<ResourceLocation> reached, List<Part> parts) {
        Set<ResourceLocation> own = new HashSet<>(reached);
        // A modifier that does not name a single table gives its loot to others as well.
        parts.stream().filter(part -> part.use.origin() == LootOrigin.MODIFIER && !String.valueOf(part.conditions).contains(LootMath.TABLE_ID)).forEach(part -> own.remove(part.use.table().orElseThrow()));
        while (own.removeIf(table -> !own.containsAll(tables.users(table)) || !Set.of(mob.type()).containsAll(owners.getOrDefault(table, Set.of())))) {}
        return own;
    }

    // ------------------------------------------------------------ for operators

    public int tableCount() {
        return tables.ids().size();
    }

    boolean exists(ResourceLocation table) {
        return tables.exists(table);
    }

    /** Why there is no such table. */
    Problem missing(ResourceLocation table) {
        return LootProblems.missing(table, tables, server.getResourceManager());
    }

    /** What is wrong with a table. An empty one is no mistake if the mob gives its items without one. */
    public List<Problem> problems(ResourceLocation table, CodexMob mob) {
        List<Problem> problems = LootProblems.of(table, tables, server.getResourceManager());
        boolean hasExtra = of(mob).stream().flatMap(drops -> drops.uses().stream()).anyMatch(use -> use.origin() == LootOrigin.EXTRA);
        return problems.stream().filter(problem -> problem.kind() != Problem.Kind.EMPTY_TABLE || !hasExtra).toList();
    }

    /** Every entry of a table on its own, as if a usual mob of this kind had died. Nothing if there is no such table. */
    public List<TableEntry> entries(ResourceLocation table, CodexMob mob, @Nullable Here here) {
        return with(mob, here, List.of(), (bodies, level) -> {
            List<LootMath.Drawn> all = new ArrayList<>();
            for (Variants body : bodies) for (LootMath.Drawn one : new LootMath(tables, context(level, body.mob()), table, rowTables, here).entries()) {
                // An entry that only comes from larger ones is no mystery.
                int known = IntStream.range(0, all.size()).filter(i -> all.get(i).entry() == one.entry() && ItemStack.isSameItemSameComponents(all.get(i).item(), one.item())).findFirst().orElse(-1);
                if (known < 0) all.add(one);
                else if (all.get(known).chance().isEmpty()) all.set(known, one);
            }
            return all.stream().map(DropBook::entry).toList();
        });
    }

    private static TableEntry entry(LootMath.Drawn drawn) {
        String type = LootMath.text(drawn.entry(), "type"), name = LootMath.text(drawn.entry(), "name");
        if (!drawn.item().isEmpty()) return new TableEntry(TableEntry.Kind.ITEM, drawn.item(), BuiltInRegistries.ITEM.getKey(drawn.item().getItem()).toString(), drawn.weight(), drawn.chance());
        return switch (LootMath.type(drawn.entry(), "type")) {
            case "tag" -> new TableEntry(TableEntry.Kind.TAG, ItemStack.EMPTY, "#" + name, drawn.weight(), drawn.chance());
            case "loot_table" -> new TableEntry(TableEntry.Kind.TABLE, ItemStack.EMPTY, LootMath.text(drawn.entry(), "value"), drawn.weight(), drawn.chance());
            case "empty" -> new TableEntry(TableEntry.Kind.NOTHING, ItemStack.EMPTY, type, drawn.weight(), drawn.chance());
            default -> new TableEntry(TableEntry.Kind.OTHER, ItemStack.EMPTY, type, drawn.weight(), drawn.chance());
        };
    }
}
