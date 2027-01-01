package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.MobEntry.ExtraDrop;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.LootMath.Amount;
import com.drehverschluss.lexiscope.drops.LootMath.Chance;
import com.drehverschluss.lexiscope.drops.LootMath.Kind;
import com.drehverschluss.lexiscope.drops.LootMath.Result;
import com.drehverschluss.lexiscope.drops.LootMath.Target;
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
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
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
    private final Map<EntityType<?>, Drops> known = new HashMap<>();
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
        if (isReady()) Constants.LOG.info("Lexiscope: the drops of {} bosses out of {} loot tables in {} ms, spread over many ticks", known.size(), tables.ids().size(), spent / 1_000_000);
    }

    private boolean step() {
        if (!isRead) {
            if (!tables.readNext() && !recipes.readNext()) isRead = true;
            return true;
        }
        CodexMob mob = waiting.poll();
        if (mob != null) known.computeIfAbsent(mob.type(), type -> calculate(mob));
        return mob != null;
    }

    public boolean isReady() {
        return isRead && waiting.isEmpty();
    }

    /** Everything at once, for whoever can't wait. */
    public void finish() {
        work(Long.MAX_VALUE);
    }

    /** Empty until all tables are read. */
    public Optional<Drops> of(CodexMob mob) {
        return isRead ? Optional.of(known.computeIfAbsent(mob.type(), type -> calculate(mob))) : Optional.empty();
    }

    // ------------------------------------------------------------ one mob

    /** @param conditions when the table is rolled, null for always */
    private record Part(Drops.Use use, @Nullable JsonElement conditions) {}

    private List<Map.Entry<DropFiles.Named<DropFiles.Source>, ResourceLocation>> sources(CodexMob mob) {
        List<Map.Entry<DropFiles.Named<DropFiles.Source>, ResourceLocation>> all = new ArrayList<>();
        for (DropFiles.Named<DropFiles.Source> source : files.sources()) {
            if (source.content().entities().stream().noneMatch(one -> fits(mob, one))) continue;
            all.add(Map.entry(source, mob.miniboss() ? source.content().minibossTable().orElse(source.content().table()) : source.content().table()));
        }
        return all;
    }

    private static boolean fits(CodexMob mob, TagOrElementLocation one) {
        return one.tag() ? mob.type().builtInRegistryHolder().tags().anyMatch(tag -> tag.location().equals(one.id())) : mob.id().equals(one.id());
    }

    private Drops calculate(CodexMob mob) {
        ServerLevel level = server.overworld();
        Mob body = Codex.create(mob.type(), level);
        if (body == null) return new Drops(List.of(), List.of(), List.of(), Set.of());
        try {
            body.moveTo(level.getSharedSpawnPos(), 0, 0);
            return calculate(mob, body.getLootTable().location(), context(level, body));
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Lexiscope: no drops for {}, something throws an error", mob.id(), e);
            return new Drops(List.of(), List.of(), List.of(), Set.of());
        } finally {
            Codex.discard(body);
        }
    }

    /** As if a player had just killed it with an empty hand. */
    private static LootContext context(ServerLevel level, Mob mob) {
        ServerPlayer player = Services.PLATFORM.nobody(level);
        return new LootContext.Builder(new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob).withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(player)).withParameter(LootContextParams.ATTACKING_ENTITY, player)
                .withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, player).withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player).create(LootContextParamSets.ENTITY)).create(Optional.empty());
    }

    private Drops calculate(CodexMob mob, ResourceLocation own, LootContext context) {
        List<Part> parts = new ArrayList<>();
        List<ExtraDrop> extra = new ArrayList<>();
        List<String> extraFrom = new ArrayList<>();
        parts.add(new Part(new Drops.Use(Optional.of(own), Optional.of(1.0), LootOrigin.OWN, ""), null));
        String file = mob.files().map(merged -> String.join(", ", merged.files().stream().map(ResourceLocation::toString).toList())).orElse("");
        mob.files().flatMap(merged -> merged.entry().lootTables()).orElse(List.of()).forEach(table -> parts.add(new Part(new Drops.Use(Optional.of(table), Optional.of(1.0), LootOrigin.FILE, file), null)));
        sources(mob).forEach(source -> parts.add(new Part(new Drops.Use(Optional.of(source.getValue()), Optional.of(1.0), LootOrigin.SOURCE, source.getKey().file().toString()), null)));
        mob.files().flatMap(merged -> merged.entry().extraDrops()).orElse(List.of()).forEach(drop -> {
            extra.add(drop);
            extraFrom.add(file);
        });
        LootMath ownMath = new LootMath(tables, context, own, rowTables);
        for (DropSource source : DropSources.all()) DropSources.ask(source, one -> {
            one.collect(server, mob, new DropSource.Out() {
                @Override
                public void table(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from) {
                    Chance chance = ownMath.all(conditions);
                    if (!chance.isNever()) parts.add(new Part(new Drops.Use(Optional.of(table), chance.exact() ? Optional.of(chance.p()) : Optional.empty(), origin, from), conditions));
                }

                @Override
                public void item(ExtraDrop drop, String from) {
                    extra.add(drop);
                    extraFrom.add(from);
                }
            });
            return true;
        }, false);

        // Every table is a roll of its own, the same item in two of them adds up.
        Result all = new Result();
        Map<Target, Integer> first = new HashMap<>();
        List<Drops.Use> uses = new ArrayList<>();
        for (Part part : parts) {
            Result one = new LootMath(tables, context, part.use.table().orElseThrow(), rowTables).roll().after(ownMath.all(part.conditions));
            one.amounts.keySet().forEach(target -> first.putIfAbsent(target, uses.size()));
            one.sometimes.forEach(target -> first.putIfAbsent(target, uses.size()));
            all.add(one);
            uses.add(part.use);
        }
        Map<Target, String> notes = new HashMap<>();
        for (int i = 0; i < extra.size(); i++) {
            ExtraDrop drop = extra.get(i);
            Optional<Item> item = BuiltInRegistries.ITEM.getOptional(drop.item());
            if (item.isEmpty()) continue;
            Target target = new Target(null, Kind.of(new ItemStack(item.get())));
            double[] amount = Chances.between((int) Math.round(drop.count().min()), (int) Math.round(drop.count().max()));
            all.add(target, new Amount(Chances.either(drop.chance(), amount, Chances.NOTHING), true));
            first.putIfAbsent(target, uses.size());
            drop.note().ifPresent(note -> notes.put(target, note));
            uses.add(new Drops.Use(Optional.empty(), Optional.of((double) drop.chance()), LootOrigin.EXTRA, extraFrom.get(i)));
        }

        Set<ResourceLocation> reached = reached(parts.stream().map(part -> part.use.table().orElseThrow()).toList());
        Set<ResourceLocation> exclusive = exclusive(mob, reached, parts);
        Predicate<Item> elsewhere = item -> !exclusive.containsAll(tables.with(item)) || !Set.of(mob.type()).containsAll(extras.getOrDefault(item, Set.of()));
        List<Drops.Line> lines = new ArrayList<>();
        LinkedHashSet<Target> targets = new LinkedHashSet<>(all.amounts.keySet());
        targets.addAll(all.sometimes);
        for (Target target : targets) {
            if (target.row() != null || target.kind() == null) continue;
            Optional<Amount> amount = Optional.ofNullable(all.amounts.get(target)).filter(one -> Chances.atLeastOne(one.chances()) > 0);
            if (amount.isEmpty() && !all.sometimes.contains(target)) continue;
            Item item = target.kind().item();
            boolean only = !elsewhere.test(item) && !recipes.canBeMade(item, elsewhere);
            lines.add(new Drops.Line(target.kind().stack(), chance(amount), amount.map(one -> Chances.amount(one.chances())).orElse(Range.of(1)), amount.map(one -> Chances.average(one.chances())).orElse(0.0), only, only ? recipes.of(item) : Recipes.Uses.NONE,
                    notes.getOrDefault(target, ""), first.getOrDefault(target, 0)));
        }
        lines.sort(Comparator.comparing((Drops.Line line) -> !line.only()).thenComparing(line -> -line.chance().orElse(-1.0)).thenComparing(line -> BuiltInRegistries.ITEM.getKey(line.item().getItem())));

        List<Drops.Row> rows = new ArrayList<>();
        for (DropFiles.Named<DropFiles.Row> row : files.rows()) {
            ResourceLocation table = row.content().table();
            Amount total = all.amounts.get(new Target(table, null));
            // A row whose table is missing is only there for whoever looks at the loot tables.
            if (total == null ? !reached.contains(table) || tables.exists(table) : Chances.atLeastOne(total.chances()) <= 0) continue;
            List<Drops.Item> items = new ArrayList<>();
            all.amounts.forEach((target, amount) -> {
                if (table.equals(target.row()) && target.kind() != null && Chances.atLeastOne(amount.chances()) > 0) items.add(new Drops.Item(target.kind().stack(), chance(Optional.of(amount))));
            });
            rows.add(new Drops.Row(row.content(), row.file(), total == null ? Optional.empty() : chance(Optional.of(total)), total == null ? Range.of(0) : Chances.amount(total.chances()), List.copyOf(items),
                    total == null ? place(table, parts) : first.getOrDefault(new Target(table, null), 0)));
        }
        return new Drops(List.copyOf(lines), List.copyOf(rows), List.copyOf(uses), reached);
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
    public List<TableEntry> entries(ResourceLocation table, CodexMob mob) {
        ServerLevel level = server.overworld();
        Mob body = Codex.create(mob.type(), level);
        if (body == null) return List.of();
        try {
            body.moveTo(level.getSharedSpawnPos(), 0, 0);
            return new LootMath(tables, context(level, body), table, rowTables).entries().stream().map(DropBook::entry).toList();
        } finally {
            Codex.discard(body);
        }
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
