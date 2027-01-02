package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.MobTags;
import com.drehverschluss.lexiscope.codex.Variants;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.MobEntry.ExtraDrop;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.LootMath.Amount;
import com.drehverschluss.lexiscope.drops.LootMath.Chance;
import com.drehverschluss.lexiscope.drops.LootMath.Kind;
import com.drehverschluss.lexiscope.drops.LootMath.Result;
import com.drehverschluss.lexiscope.drops.LootMath.Target;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import com.google.gson.JsonElement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * What every mob drops. Made anew at the start and after {@code /reload}, then it reads all loot tables and recipes a little in every tick, so that the server never
 * waits for it. Nothing is rolled.
 */
public final class DropBook {
    /** How a pool looks as long as no file in {@code drop_rows} says something else about its table. */
    private static final DropFiles.Look TREASURE = new DropFiles.Look("lexiscope.row.treasure", Optional.empty(), 50, Optional.empty(), List.of(), false);

    private final MinecraftServer server;
    private final DropFiles.Loaded files;
    private final LootTables tables;
    private final Recipes recipes;
    private final LootMath.Rows rowSets;
    /** What can come out of a table that is rolled on its own, see {@link Calculation#possible}. */
    private final Map<List<Object>, Possible> pools = new HashMap<>();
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
        Map<ResourceLocation, Set<Item>> items = new LinkedHashMap<>();
        for (DropFiles.Named<DropFiles.Row> row : files.rows()) if (row.content().table().isEmpty()) items.put(row.file(), row.content().items().stream().flatMap(one -> one.tag() ? LootTables.tag(one.id().toString()).stream() : BuiltInRegistries.ITEM.getOptional(one.id()).stream()).collect(Collectors.toUnmodifiableSet()));
        rowSets = new LootMath.Rows(files.rows().stream().flatMap(row -> row.content().table().stream()).collect(Collectors.toUnmodifiableSet()), items);
        waiting = new ArrayDeque<>(codex.mobs().stream().filter(CodexMob::isBoss).toList());
        bosses = waiting.size();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) owner(type.getDefaultLootTable().location(), type);
        for (CodexMob mob : codex.mobs()) {
            sources(mob).forEach(source -> owner(source.getValue(), mob.type()));
            mob.files().map(EntryFiles.Merged::entry).ifPresent(entry -> {
                entry.lootTables().forEach(table -> owner(table, mob.type()));
                entry.extraDrops().forEach(drop -> BuiltInRegistries.ITEM.getOptional(drop.item()).ifPresent(item -> extras.computeIfAbsent(item, key -> new HashSet<>()).add(mob.type())));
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

    /** @param here where the player is who asks. For a boss the place where it lives, see {@link Here#ofBoss} */
    public Optional<Drops> of(CodexMob mob, @Nullable Here here) {
        if (!isRead) return Optional.empty();
        Drops drops = known.get(mob.id());
        if (drops == null) known.put(mob.id(), drops = calculate(mob, null));
        return Optional.of(here == null || !drops.asksPlace() ? drops : calculate(mob, here));
    }

    // ------------------------------------------------------------ one mob

    /** @param conditions when the table is rolled, null for always */
    private record Part(Drops.Use use, LootMath.Chance when, @Nullable JsonElement conditions, boolean isChest) {}

    /** @param nothing how likely it is that nothing comes at all @param isSure that number is true */
    private record Possible(List<ItemStack> items, double nothing, boolean isSure) {}

    /** Nothing but its own table, see {@link com.drehverschluss.lexiscope.data.MobEntry.Loot#onlyOwn}. */
    public static boolean onlyOwnLoot(CodexMob mob) {
        return mob.files().map(merged -> merged.entry().onlyOwnLoot()).orElse(false);
    }

    /** Neither {@code drop_sources} nor the Power Level of a script reach it. */
    public static boolean isOutOfReach(CodexMob mob) {
        return onlyOwnLoot(mob) && mob.files().filter(merged -> merged.entry().scriptedLoot()).isEmpty();
    }

    private List<Map.Entry<DropFiles.Named<DropFiles.Source>, ResourceLocation>> sources(CodexMob mob) {
        if (isOutOfReach(mob)) return List.of();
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
            bodies.forEach(body -> {
                body.mob().moveTo(here == null ? level.getSharedSpawnPos() : here.place(), 0, 0);
                if (here != null) here.mobLevel().ifPresent(levels -> StrengthSources.setLevel(body.mob(), (int) levels.min()));
                // Other mods also recognize their own mobs by it.
                mob.special().flatMap(special -> special.file().content().marker()).flatMap(GroupFiles.Marker::persistentData).ifPresent(marker -> Services.PLATFORM.persistentData(body.mob()).putBoolean(marker, true));
            });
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

    private ServerPlayer killer(ServerLevel level, @Nullable Here here) {
        ServerPlayer player = Services.PLATFORM.nobody(level);
        if (here != null) for (DropSource source : DropSources.all()) DropSources.ask(source, one -> {
            one.prepare(player, here);
            return true;
        }, false);
        return player;
    }

    /** As if a player had just killed it with an empty hand. */
    private LootMath.Situation killed(ServerLevel level, CodexMob entry, Mob mob, @Nullable Here here) {
        ServerPlayer player = killer(level, here);
        boolean isLate = entry.files().map(merged -> merged.entry().lateLoot()).orElse(false);
        LootParams.Builder params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob).withParameter(LootContextParams.ORIGIN, mob.position()).withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player)
                .withParameter(LootContextParams.DAMAGE_SOURCE, isLate ? level.damageSources().generic() : level.damageSources().playerAttack(player));
        if (!isLate) params.withParameter(LootContextParams.ATTACKING_ENTITY, player).withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, player);
        return LootMath.Situation.of(params.create(LootContextParamSets.ENTITY), false);
    }

    /** As if a player had just opened a chest where the mob has died. */
    private LootMath.Situation opened(ServerLevel level, Mob mob, @Nullable Here here) {
        return LootMath.Situation.of(new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, killer(level, here)).withParameter(LootContextParams.ORIGIN, mob.position()).create(LootContextParamSets.CHEST), true);
    }

    /** A table for chests that a boss leaves behind. */
    private boolean isChest(ResourceLocation table) {
        com.google.gson.JsonObject json = tables.json(table);
        return json != null && LootMath.type(json, "type").equals("chest") || table.getPath().startsWith("chests/");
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
        /** Whole lines that sources give, the same ones for all bodies. */
        private final List<Drops.Row> ready = new ArrayList<>();
        private boolean isFilled;
        /** Places where something else makes sure that whatever is there drops. */
        private final Map<EquipmentSlot, Double> sure = new EnumMap<>(EquipmentSlot.class);
        private List<Gathered.Alone> alone = List.of();
        /** For a special entry: the other mobs it can be, in memory. */
        private final List<Mob> others = new ArrayList<>();
        /** What sources say about this mob and not about a table. */
        private List<Gathered.Extra> named = List.of();
        private boolean asksPlace, asksLevel;

        Calculation(CodexMob mob, @Nullable Here here, List<Variants> bodies, ServerLevel level) {
            this.mob = mob;
            this.here = here;
            this.bodies = bodies;
            this.level = level;
        }

        private LootMath math(ResourceLocation table, LootMath.Situation now) {
            return new LootMath(tables, now, table, rowSets, here);
        }

        private void asked(LootMath math) {
            asksPlace |= math.asksPlace();
            asksLevel |= math.asksLevel();
        }

        private Gathered gathered(ResourceLocation table, LootMath.Situation now) {
            LootMath math = math(table, now);
            Gathered all = new Gathered(math);
            all.ask(source -> source.collect(server, new DropSource.Asked(table, here, now.isChest()), all));
            asked(math);
            asksPlace |= all.asks;
            return all;
        }

        private int use(Drops.Use use) {
            int known = uses.indexOf(use);
            if (known >= 0) return known;
            uses.add(use);
            return uses.size() - 1;
        }

        Drops run() {
            try {
                if (mob.special().isPresent()) for (EntityType<?> type : kinds()) {
                    Mob other = type == mob.type() ? null : Codex.create(type, level);
                    if (other == null) continue;
                    other.moveTo(bodies.getFirst().mob().position());
                    others.add(other);
                }
                return all();
            } finally {
                others.forEach(Codex::discard);
            }
        }

        /** All mobs a special entry can stand for, also {@link CodexMob#type}. Empty if nobody knows. */
        private Set<EntityType<?>> kinds() {
            List<TagOrElementLocation> members = mob.special().orElseThrow().file().content().members();
            Set<EntityType<?>> kinds = new LinkedHashSet<>();
            if (!members.isEmpty()) BuiltInRegistries.ENTITY_TYPE.stream().filter(type -> members.stream().anyMatch(one -> MobTags.fits(type, one))).forEach(kinds::add);
            else for (DropSource source : DropSources.all()) kinds.addAll(DropSources.ask(source, one -> one.kinds(mob), List.of()));
            return kinds;
        }

        private LootMath.Situation dead(Mob body) {
            LootMath.Situation killed = killed(level, mob, body, here);
            return mob.special().isEmpty() ? killed : killed.with(others.stream().map(other -> killed(level, mob, other, here)).toList());
        }

        private Drops all() {
            LootMath.Situation killed = dead(bodies.getFirst().mob());
            LootMath places = math(mob.type().getDefaultLootTable().location(), killed);
            Gathered own = new Gathered(places);
            if (!onlyOwnLoot(mob)) own.ask(source -> source.mob(server, mob, bodies.getFirst().mob(), here, own));
            if (!own.isDressed) own.equipped.forEach(one -> equipped(one, bodies.getFirst().mob()));
            alone = own.alone;
            named = own.extras;
            List<Result> results = rolled();
            own.rows.forEach(this::ready);
            asksPlace |= own.asks;

            Set<ResourceLocation> reached = reached(parts.stream().map(part -> part.use.table().orElseThrow()).toList());
            // Whatever a special entry stands for drops its own things, nobody can name them here.
            List<Drops.Line> lines = mob.special().isPresent() ? List.of() : lines(results, reached);
            List<Drops.Row> rows = new ArrayList<>(tableRows(results, reached));
            RuleRows rules = new RuleRows(places, here, new RuleRows.Tables() {
                @Override
                public RuleRows.Rolled roll(ResourceLocation table) {
                    LootMath math = math(table, killed);
                    RuleRows.Rolled rolled = rolled(math.roll());
                    asked(math);
                    return rolled;
                }

                @Override
                public RuleRows.Rolled open(ResourceLocation table) {
                    Possible all = possible(table, opened(level, bodies.getFirst().mob(), here));
                    return new RuleRows.Rolled(all.isSure ? Optional.of(1 - all.nothing) : Optional.empty(), Range.of(1), all.items.stream().map(item -> new Drops.Item(item, Optional.empty())).toList());
                }
            });
            own.tableRows.forEach(row -> ready(row, killed));
            for (RuleRows.Made made : onlyOwnLoot(mob) ? List.<RuleRows.Made>of() : rules.of(mob, uses.size())) {
                uses.add(new Drops.Use(Optional.empty(), made.row().chance(), LootOrigin.RULE, made.file().toString()));
                rows.add(made.row());
            }
            asked(places);
            asksPlace |= rules.asksPlace();
            rows.addAll(ready);
            return new Drops(List.copyOf(lines), merged(rows), List.copyOf(uses), reached, asksPlace);
        }

        /** What every size and color drops. If the level of the mob matters, also for every level it can have here. */
        private List<Result> rolled() {
            List<Result> results = bodies.stream().map(this::roll).toList();
            if (!asksLevel || here == null || here.mobLevel().isEmpty() || here.mobLevel().get().isFixed()) return results;
            int low = (int) here.mobLevel().get().min(), high = (int) here.mobLevel().get().max(), step = Math.max(1, (high - low) / 12);
            List<Result> all = new ArrayList<>(results);
            for (int one = Math.min(high, low + step); ; one = Math.min(high, one + step)) {
                int now = one;
                bodies.forEach(body -> StrengthSources.setLevel(body.mob(), now));
                for (int i = 0; i < bodies.size(); i++) all.set(i, all.get(i).or(roll(bodies.get(i))));
                if (one == high) return all;
            }
        }

        private RuleRows.Rolled rolled(Result result) {
            List<Drops.Item> items = new ArrayList<>();
            result.amounts.forEach((target, amount) -> {
                if (target.kind() != null && Chances.atLeastOne(amount.chances()) > 0) items.add(new Drops.Item(target.kind().stack(), chance(Optional.of(amount))));
            });
            Optional<Amount> all = result.amounts.entrySet().stream().filter(one -> one.getKey().kind() == null && !one.getKey().equals(Target.STACKS)).map(Map.Entry::getValue).reduce(Amount::and);
            return new RuleRows.Rolled(chance(all), all.map(one -> Chances.amount(one.chances())).orElse(Range.of(1)), items);
        }

        /**
         * Everything that can come out of a table if it is rolled on its own, with everything mods add to it, and with what comes from there.
         */
        private Possible possible(ResourceLocation table, LootMath.Situation now) {
            return possible(table, now, new HashSet<>());
        }

        private Possible possible(ResourceLocation table, LootMath.Situation now, Set<ResourceLocation> open) {
            // A table never adds itself again.
            if (!open.add(table)) return new Possible(List.of(), 1, true);
            List<Object> key = List.of(table, now.isChest(), mob.type(), here == null ? "" : List.of(here.worldTier(), here.level().dimension(), here.mobLevel()));
            Possible known = pools.get(key);
            if (known == null) {
                boolean before = asksPlace;
                asksPlace = false;
                known = find(table, now, open);
                if (!asksPlace || here == null || !here.isExact()) pools.put(key, known);
                asksPlace |= before;
            }
            open.remove(table);
            return known;
        }

        private Possible find(ResourceLocation table, LootMath.Situation now, Set<ResourceLocation> open) {
            Map<Kind, ItemStack> all = new LinkedHashMap<>();
            double nothing = 1;
            boolean isSure = true;
            Gathered gathered = gathered(table, now);
            List<Gathered.Table> these = new ArrayList<>(List.of(new Gathered.Table(table, Chance.ALWAYS, null, LootOrigin.OWN, "")));
            these.addAll(gathered.tables);
            for (Gathered.Table one : these) {
                LootMath math = new LootMath(tables, now, one.id(), LootMath.Rows.NONE, here);
                Result result = math.roll().after(one.when());
                asked(math);
                for (Map.Entry<Target, Amount> amount : result.amounts.entrySet()) {
                    double some = Chances.atLeastOne(amount.getValue().chances());
                    if (amount.getKey().kind() != null && some > 0) all.putIfAbsent(amount.getKey().kind(), amount.getKey().kind().stack());
                    if (amount.getKey().equals(Target.STACKS)) {
                        nothing *= 1 - some;
                        isSure &= amount.getValue().exact();
                    }
                }
            }
            for (Gathered.Extra extra : gathered.extras) BuiltInRegistries.ITEM.getOptional(extra.drop().item()).ifPresent(item -> all.putIfAbsent(Kind.of(new ItemStack(item)), new ItemStack(item)));
            isSure &= gathered.extras.isEmpty();
            for (Gathered.Row row : gathered.rows) {
                row.roll().items().forEach(item -> all.putIfAbsent(Kind.of(item.item()), item.item()));
                nothing *= 1 - row.when().p() * row.roll().chance().orElse(0.0);
            }
            for (Gathered.TableRow row : gathered.tableRows) {
                RuleRows.Rolled rolled = rolled(roll(row, now));
                rolled.items().forEach(item -> all.putIfAbsent(Kind.of(item.item()), item.item()));
                nothing *= 1 - row.chance() * rolled.chance().orElse(0.0);
            }
            for (Gathered.Pool pool : gathered.pools) {
                Possible inside = possible(pool.table(), now, open);
                inside.items.stream().filter(item -> !pool.without().test(item)).forEach(item -> all.putIfAbsent(Kind.of(item), item));
                nothing *= inside.nothing;
                isSure &= inside.isSure;
            }
            return new Possible(List.copyOf(all.values()), nothing, isSure || nothing <= 0);
        }

        /** Every table is a roll of its own, the same item in two of them adds up. */
        private Result roll(Variants body) {
            LootMath.Situation killed = dead(body.mob());
            ResourceLocation own = body.mob().getLootTable().location();
            List<Part> these = new ArrayList<>();
            List<Gathered.Extra> extra = new ArrayList<>();
            List<Gathered.Row> rows = new ArrayList<>();
            List<Gathered.TableRow> tableRows = new ArrayList<>();
            List<Gathered.Pool> pools = new ArrayList<>();
            String file = mob.files().map(merged -> String.join(", ", merged.files().stream().map(ResourceLocation::toString).toList())).orElse("");
            these.add(new Part(new Drops.Use(Optional.of(own), Optional.of(1.0), LootOrigin.OWN, ""), Chance.ALWAYS, null, false));
            mob.files().map(merged -> merged.entry().lootTables()).orElse(List.of()).forEach(table -> these.add(new Part(new Drops.Use(Optional.of(table), Optional.of(1.0), LootOrigin.FILE, file), Chance.ALWAYS, null, isChest(table))));
            // Mods add their loot to every table that is rolled on its own, also to the one of a death chest.
            List<Part> alone = new ArrayList<>(these);
            this.alone.forEach(one -> {
                Part part = new Part(new Drops.Use(Optional.of(one.table()), Optional.of(one.chance()), LootOrigin.MODIFIER, one.from()), new Chance(one.chance(), true, null), null, false);
                if (!one.isShown() && tables.hasPools(one.table())) these.add(part);
                alone.add(part);
            });
            for (Part part : alone) {
                Chance when = part.when;
                LootMath.Situation now = part.isChest ? opened(level, body.mob(), here) : killed;
                Gathered more = gathered(part.use.table().orElseThrow(), now);
                more.tables.forEach(table -> these.add(new Part(table.use(), table.when().and(when), table.conditions(), part.isChest)));
                more.extras.forEach(one -> extra.add(new Gathered.Extra(one.drop(), one.when().and(when), one.from())));
                more.rows.forEach(one -> rows.add(new Gathered.Row(one.roll(), one.when().and(when), one.origin(), one.from())));
                more.tableRows.forEach(one -> tableRows.add(new Gathered.TableRow(one.look(), one.table(), one.inline(), one.chance() * when.p(), one.from())));
                // Items of a pool have no number, so it would look like they always come.
                if (when.p() >= 1) pools.addAll(more.pools);
            }
            if (mob.special().isPresent()) {
                // It stands for several mobs, so only what is there for all of them counts.
                these.removeIf(part -> part.use.origin() != LootOrigin.MODIFIER || String.valueOf(part.conditions).contains(LootMath.TABLE_ID));
                extra.clear();
                pools.clear();
            }
            sources(mob).forEach(source -> these.add(new Part(new Drops.Use(Optional.of(source.getValue()), Optional.of(1.0), LootOrigin.SOURCE, source.getKey().file().toString()), Chance.ALWAYS, null, false)));
            extra.addAll(named);
            mob.files().map(merged -> merged.entry().extraDrops()).orElse(List.of()).forEach(drop -> extra.add(new Gathered.Extra(drop, Chance.ALWAYS, file)));

            Result all = new Result();
            for (Part part : these) {
                LootMath math = math(part.use.table().orElseThrow(), part.isChest ? opened(level, body.mob(), here) : killed);
                Result one = math.roll().after(part.when);
                int use = use(part.use);
                one.amounts.keySet().forEach(target -> first.putIfAbsent(target, use));
                one.sometimes.keySet().forEach(target -> first.putIfAbsent(target, use));
                all.add(one);
                asked(math);
            }
            these.stream().filter(part -> parts.stream().noneMatch(known -> known.use.equals(part.use))).forEach(parts::add);
            for (Gathered.Extra one : extra) {
                ExtraDrop drop = one.drop();
                Optional<Item> item = BuiltInRegistries.ITEM.getOptional(drop.item());
                if (item.isEmpty()) continue;
                Target target = new Target(null, Kind.of(new ItemStack(item.get())));
                double[] amount = Chances.between((int) Math.round(drop.count().min()), (int) Math.round(drop.count().max()));
                Result result = new Result();
                if (drop.chance() > 0) result.add(target, new Amount(Chances.either(drop.chance(), amount, Chances.NOTHING), true));
                else result.never(target, null);
                all.add(result.after(one.when()));
                drop.equipment().ifPresent(how -> worn.put(target, how == ExtraDrop.Equipped.ALWAYS ? Drops.Worn.ALWAYS : Equipable.get(target.kind().stack()) == null ? Drops.Worn.HELD : Drops.Worn.of(Equipable.get(target.kind().stack()).getEquipmentSlot())));
                first.putIfAbsent(target, use(new Drops.Use(Optional.empty(), one.when().exact() ? Optional.of((double) drop.chance()) : Optional.empty(), LootOrigin.EXTRA, one.from())));
                drop.note().ifPresent(note -> notes.put(target, note));
            }
            Set<ResourceLocation> byFile = extra.stream().map(one -> one.drop().item()).collect(Collectors.toSet());
            for (Equipment.Piece piece : mob.special().isPresent() || onlyOwnLoot(mob) ? List.<Equipment.Piece>of() : equipment(body.mob())) {
                Target target = new Target(null, piece.kind());
                // A file knows it better. And a guess must not take away the number of a loot table.
                if (byFile.contains(BuiltInRegistries.ITEM.getKey(piece.kind().item())) || piece.chance().isEmpty() && all.amounts.containsKey(target)) continue;
                Result one = new Result();
                if (piece.why().isPresent()) one.never(target, piece.why().get());
                else one.add(target, new Amount(Chances.either(piece.chance().map(p -> sure(piece.slot(), p)).orElse(0.5), Chances.ONE, Chances.NOTHING), piece.chance().isPresent()));
                all.add(one);
                worn.putIfAbsent(target, piece.worn());
                first.putIfAbsent(target, use(new Drops.Use(Optional.empty(), Optional.empty(), LootOrigin.EQUIPMENT, "")));
            }
            if (!isFilled) {
                isFilled = true;
                rows.forEach(this::ready);
                tableRows.forEach(row -> ready(row, killed));
                pools.forEach(pool -> ready(pool, killed));
            }
            return all;
        }

        private Result roll(Gathered.TableRow row, LootMath.Situation now) {
            LootMath math = new LootMath(tables, now, row.table() == null ? mob.type().getDefaultLootTable().location() : row.table(), LootMath.Rows.NONE, here);
            Result result = row.inline() == null ? math.roll() : math.roll(row.inline());
            asked(math);
            return result;
        }

        private void ready(Gathered.TableRow row, LootMath.Situation now) {
            RuleRows.Rolled rolled = rolled(roll(row, now));
            if (rolled.items().isEmpty()) return;
            Optional<ResourceLocation> table = Optional.ofNullable(row.table());
            Optional<Double> chance = rolled.chance().map(p -> p * row.chance());
            ready.add(new Drops.Row(row.look(), table.orElse(row.look().id()), table, chance, rolled.amount(), rolled.items().stream().map(item -> new Drops.Item(item.item(), item.chance().map(p -> p * row.chance()))).toList(),
                    use(new Drops.Use(table, table.isPresent() ? Optional.of(row.chance()) : chance, LootOrigin.MODIFIER, row.from())), Optional.empty()));
        }

        private double sure(@Nullable EquipmentSlot slot, double chance) {
            double always = slot == null ? 0 : sure.getOrDefault(slot, 0.0);
            return always + (1 - always) * chance;
        }

        private List<Equipment.Piece> equipment(Mob body) {
            return equipment.computeIfAbsent(mob.id(), id -> Equipment.of(body));
        }

        private void equipped(Gathered.Equipped one, Mob body) {
            Set<EquipmentSlot> taken = equipment(body).stream().filter(piece -> piece.worn() == Drops.Worn.ALWAYS && piece.slot() != null).map(Equipment.Piece::slot).collect(Collectors.toSet());
            List<Drops.Item> items = new ArrayList<>();
            double chance = 0;
            for (DropSource.Piece piece : one.pieces()) {
                if (taken.contains(piece.slot())) sure.merge(piece.slot(), piece.chance(), Double::sum);
                else {
                    items.add(new Drops.Item(piece.item(), Optional.of(piece.chance())));
                    chance += piece.chance();
                }
            }
            if (!items.isEmpty()) ready.add(new Drops.Row(one.look(), one.look().id(), Optional.empty(), Optional.of(chance), Range.of(1), items, use(new Drops.Use(Optional.empty(), Optional.of(chance), LootOrigin.EQUIPMENT, one.from())), Optional.empty()));
        }

        private void ready(Gathered.Row row) {
            LootMath.Chance when = row.when();
            Optional<Double> chance = when.exact() ? row.roll().chance().map(p -> p * when.p()) : Optional.empty();
            int use = use(new Drops.Use(Optional.empty(), chance, row.origin(), row.from()));
            ready.add(new Drops.Row(row.roll().look(), row.roll().look().id(), Optional.empty(), when.isNever() ? Optional.empty() : chance, Range.of(1),
                    row.roll().items().stream().map(item -> new Drops.Item(item.item(), when.exact() && !when.isNever() ? item.chance().map(p -> p * when.p()) : Optional.empty())).toList(), use, when.isNever() ? Optional.ofNullable(when.why()) : Optional.empty()));
        }

        private void ready(Gathered.Pool pool, LootMath.Situation now) {
            List<ItemStack> items = possible(pool.table(), now).items.stream().filter(item -> !pool.without().test(item)).toList();
            if (items.isEmpty()) return;
            DropFiles.Look look = files.rows().stream().filter(row -> row.content().table().equals(Optional.of(pool.table()))).map(row -> row.content().look()).findFirst().orElse(TREASURE);
            int use = use(new Drops.Use(Optional.of(pool.table()), Optional.of(1.0), LootOrigin.POOL, pool.from()));
            ready.add(new Drops.Row(look, pool.table(), Optional.of(pool.table()), Optional.empty(), Range.of(pool.count()), items.stream().map(item -> new Drops.Item(item, Optional.empty())).toList(), use, Optional.empty(), Optional.of(new Drops.Pieces(pool.count(), pool.most())), false));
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
            // A pool also gives its items to others.
            Set<Item> shared = ready.stream().flatMap(row -> row.items().stream()).map(item -> item.item().getItem()).collect(Collectors.toCollection(HashSet::new));
            // So do mods that give an item without a table.
            named.forEach(one -> BuiltInRegistries.ITEM.getOptional(one.drop().item()).ifPresent(shared::add));
            Predicate<Item> elsewhere = item -> shared.contains(item) || !exclusive.containsAll(tables.with(item)) || !Set.of(mob.type()).containsAll(extras.getOrDefault(item, Set.of()));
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
                boolean isTable = row.content().table().isPresent();
                ResourceLocation table = row.content().table().orElse(row.file());
                Target whole = new Target(table, null);
                Together total = together(results, whole);
                // If it is only for other mobs, nobody misses it here.
                Optional<Why> why = total.why.filter(one -> one.kind() != Why.Kind.CONDITIONS);
                // A row whose table is missing is only there for whoever looks at the loot tables.
                boolean isMissing = isTable && total.amount.isEmpty() && total.why.isEmpty() && reached.contains(table) && !tables.exists(table);
                if (total.amount.isEmpty() && why.isEmpty() && !isMissing) continue;
                List<Drops.Item> items = new ArrayList<>();
                for (Target target : targets(results)) {
                    if (!table.equals(target.row()) || target.kind() == null) continue;
                    Together one = together(results, target);
                    if (one.amount.isPresent() || why.isPresent()) items.add(new Drops.Item(target.kind().stack(), chance(one.amount)));
                }
                rows.add(new Drops.Row(row.content().look(), row.file(), row.content().table(), chance(total.amount), total.amount.map(one -> Chances.amount(one.chances())).orElse(Range.of(why.isPresent() ? 1 : 0)), List.copyOf(items),
                        isMissing ? place(table, parts) : first.getOrDefault(whole, 0), why));
            }
            return rows;
        }
    }

    /** Rows that have the same name are one row for a reader. */
    private static List<Drops.Row> merged(List<Drops.Row> rows) {
        Map<Object, Drops.Row> all = new LinkedHashMap<>();
        for (Drops.Row row : rows) all.merge(List.of(row.look().name(), row.pieces().isPresent(), row.why().isPresent()), row, DropBook::both);
        Set<Item> pool = all.values().stream().filter(row -> row.pieces().isPresent()).flatMap(row -> row.items().stream()).map(item -> item.item().getItem()).collect(Collectors.toSet());
        return all.values().stream().map(row -> row.pieces().isEmpty() && row.items().stream().anyMatch(item -> pool.contains(item.item().getItem())) ? row.alsoInPool() : row)
                .sorted(Comparator.comparingInt(row -> row.look().order())).toList();
    }

    /** Each of them is a roll of its own. */
    private static Drops.Row both(Drops.Row a, Drops.Row b) {
        Map<Kind, Optional<Double>> items = new LinkedHashMap<>();
        for (Drops.Row row : List.of(a, b)) for (Drops.Item item : row.items()) items.merge(Kind.of(item.item()), item.chance(), DropBook::either);
        Optional<Drops.Pieces> pieces = a.pieces().flatMap(one -> b.pieces().map(other -> new Drops.Pieces(one.count() + other.count(), one.most() == 0 || other.most() == 0 ? Math.max(one.most(), other.most()) : Math.min(one.most(), other.most()))));
        return new Drops.Row(a.look(), a.id(), a.table(), either(a.chance(), b.chance()), new Range(Math.min(a.amount().min(), b.amount().min()), a.amount().max() + b.amount().max()),
                items.entrySet().stream().map(one -> new Drops.Item(one.getKey().stack(), one.getValue())).toList(), a.use(), a.why(), pieces, false);
    }

    private static Optional<Double> either(Optional<Double> a, Optional<Double> b) {
        return a.flatMap(x -> b.map(y -> 1 - (1 - x) * (1 - y)));
    }

    /** Two sizes of the same mob. Only if both are the same there is a number. */
    static Amount both(Amount a, Amount b) {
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
            for (Variants body : bodies) for (LootMath.Drawn one : new LootMath(tables, isChest(table) ? opened(level, body.mob(), here) : killed(level, mob, body.mob(), here), table, rowSets, here).entries()) {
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
