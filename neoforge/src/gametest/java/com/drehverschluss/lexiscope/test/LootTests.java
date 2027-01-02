package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.DropBook;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.network.DropsRequest;
import com.drehverschluss.lexiscope.network.MobDrops;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;

/** The loot of other mods: what Lexiscope has calculated against mobs that really die, with whatever loot mods, files and scripts are installed. */
final class LootTests {
    static final int KILLS = Integer.getInteger("lexiscope.kills", 2000), PARTS = 4;
    static final boolean APOTHEOSIS = ModList.get().isLoaded("apotheosis"), POOLS = ModList.get().isLoaded("lootintegrations");
    private static final boolean ANY = APOTHEOSIS || POOLS || ModList.get().isLoaded("dynamic_difficulty") || ModList.get().isLoaded("spell_engine") || ModList.get().isLoaded("flaskborne") || ModList.get().isLoaded("brutalbosses") || ModList.get().isLoaded("renegades");

    private LootTests() {}

    static void register() {
        if (!ANY) return;
        int[] tiers = APOTHEOSIS ? new int[] {0, 3} : new int[] {0};
        for (int tier : tiers) for (int where = 0; where < 5; where++) {
            int place = where;
            TestList.add("loot_mobs_" + where + "_tier_" + tier, helper -> mobs(helper, place, tier));
        }
        for (int i = 0; i < PARTS; i++) {
            int part = i;
            TestList.add("loot_bosses_" + i, helper -> bosses(helper, part, false));
            if (POOLS) TestList.add("loot_pools_" + i, helper -> bosses(helper, part, true));
        }
        WorldKills.register();
        if (APOTHEOSIS) TestList.add("loot_two_players", LootTests::twoPlayers);
        GroupKills.register();
        TestList.add("loot_check", RuleTests::checkOfPack);
    }

    // ------------------------------------------------------------ killing

    /** Everything that falls to the ground because of one death. Nothing of it stays. */
    static final class Watch implements AutoCloseable {
        final List<ItemStack> items = new ArrayList<>();
        /** The last one that wanted to join. */
        Mob mob;
        private final Consumer<LivingDropsEvent> drops = event -> {
            event.getDrops().forEach(one -> items.add(one.getItem()));
            event.setCanceled(true);
        };
        private final Consumer<LivingExperienceDropEvent> experience = event -> event.setCanceled(true);
        private final Consumer<EntityJoinLevelEvent> joins = event -> {
            if (event.getEntity() instanceof ItemEntity one) items.add(one.getItem());
            if (event.getEntity() instanceof Mob one) mob = one;
            if (!(event.getEntity() instanceof net.minecraft.world.entity.player.Player)) event.setCanceled(true);
        };

        Watch() {
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDropsEvent.class, drops);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingExperienceDropEvent.class, experience);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, EntityJoinLevelEvent.class, joins);
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(drops);
            NeoForge.EVENT_BUS.unregister(experience);
            NeoForge.EVENT_BUS.unregister(joins);
        }
    }

    /** Loot Integrations gives the same items again for some ticks. Here everything happens in a single one. */
    static final class Integrations {
        static Map<Object, List<?>> all() {
            try {
                @SuppressWarnings("unchecked")
                Map<Object, List<?>> map = (Map<Object, List<?>>) Class.forName("com.lootintegrations.loot.LootModifierManager").getField("lootOptionsMap").get(null);
                return map;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        static void forget() {
            try {
                for (List<?> some : all().values()) for (Object one : some) {
                    Field last = one.getClass().getDeclaredField("lastLootCreation");
                    last.setAccessible(true);
                    last.setLong(one, -1000);
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static final Method DROP;

    static {
        try {
            DROP = LivingEntity.class.getDeclaredMethod("dropAllDeathLoot", ServerLevel.class, DamageSource.class);
            DROP.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** For a {@link Watch}: everything the mob drops. */
    static List<ItemStack> drops(Mob mob, Bot bot, ServerLevel level, Watch watch) throws ReflectiveOperationException {
        drops(mob, bot, level);
        return watch.items.stream().filter(item -> !item.isEmpty()).toList();
    }

    private static void drops(Mob mob, Bot bot, ServerLevel level) throws ReflectiveOperationException {
        mob.tickCount = 100;
        mob.setLastHurtByPlayer(bot.player);
        if (POOLS) Integrations.forget();
        mob.deathTime = 1; // mobs of Mowzie's Mobs only drop something once they have fallen over
        DROP.invoke(mob, level, level.damageSources().playerAttack(bot.player));
    }

    /** @return the items of one death, or null if it was no usual mob */
    private static List<ItemStack> kill(CodexMob entry, Bot bot, ServerLevel level, BlockPos place, Optional<Range> levels, Watch watch, boolean withPools) throws ReflectiveOperationException {
        Mob mob = (Mob) entry.type().create(level);
        mob.moveTo(place, 0, 0);
        try {
            if (!entry.isBoss()) {
                EventHooks.finalizeMobSpawn(mob, level, new DifficultyInstance(Difficulty.HARD, 2_000_000, 4_000_000, 1), MobSpawnType.NATURAL, null);
                if (mob.getPersistentData().getAllKeys().stream().anyMatch(key -> key.startsWith("apoth.boss") || key.startsWith("apoth.miniboss"))) return null;
            }
            if (mob instanceof AgeableMob child) child.setAge(0);
            levels.ifPresent(range -> StrengthSources.setLevel(mob, (int) range.min() + level.getRandom().nextInt((int) (range.max() - range.min()) + 1)));
            watch.items.clear();
            drops(mob, bot, level);
            return watch.items.stream().filter(item -> !item.isEmpty()).toList();
        } finally {
            mob.discard();
        }
    }

    // ------------------------------------------------------------ comparing

    /** A line or a row with what it can give. @param chance empty if nobody knows it */
    private record Source(String name, Optional<Double> chance, Set<Item> items, boolean isPool) {}

    private static List<Source> sources(Drops drops) {
        List<Source> all = new ArrayList<>();
        // Nobody here is a captain or is killed by lightning. And the rules of the test files are not rolled by any script.
        for (Drops.Line line : drops.lines()) if (line.why().isEmpty()) all.add(new Source(BuiltInRegistries.ITEM.getKey(line.item().getItem()).toString(), line.variants().isEmpty() ? line.chance() : Optional.empty(), Set.of(line.item().getItem()), false));
        for (Drops.Row row : drops.rows()) if (row.why().isEmpty() && !row.id().getNamespace().startsWith(TestMod.ID)) all.add(new Source(row.look().name().replace("lexiscope.row.", ""), row.chance(), row.items().stream().map(item -> item.item().getItem()).collect(Collectors.toCollection(LinkedHashSet::new)), row.pieces().isPresent()));
        return all;
    }

    /** Sources that share items can't be told apart in a drop, so they are compared together. */
    private static List<List<Source>> clusters(List<Source> all) {
        List<List<Source>> clusters = new ArrayList<>();
        for (Source one : all) {
            List<Source> mine = new ArrayList<>(List.of(one));
            clusters.removeIf(other -> {
                boolean isShared = other.stream().anyMatch(source -> source.items.stream().anyMatch(item -> mine.stream().anyMatch(own -> own.items.contains(item))));
                if (isShared) mine.addAll(other);
                return isShared;
            });
            clusters.add(mine);
        }
        return clusters;
    }

    static final class Report {
        final List<String> table = new ArrayList<>(List.of("mob;place;tier;what;calculated;real;kills;deviations")), wrong = new ArrayList<>();
        int compared, unknown;
        double worst;

        void line(String who, String where, int tier, String what, double p, double seen, int kills) {
            double spread = Math.sqrt(Math.max(p * (1 - p), 0) * kills), off = Math.abs(seen - p * kills), deviations = spread == 0 ? off == 0 ? 0 : 99 : off / spread;
            compared++;
            if (spread > 0) worst = Math.max(worst, deviations);
            String text = String.format(Locale.ROOT, "%s;%s;%d;%s;%.4f%%;%.4f%%;%d;%.1f", who, where, tier, what, p * 100, seen * 100 / kills, kills, deviations);
            table.add(text);
            if (off > 5 * spread + 2.5) wrong.add(text);
        }

        void done(String name) {
            try {
                Files.write(Path.of(name + ".csv"), table);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            TestMod.LOG.info("[CMP] {}: {} chances compared, {} without a number, farthest off {} standard deviations, {} wrong", name, compared, unknown, String.format(Locale.ROOT, "%.1f", worst), wrong.size());
            wrong.stream().limit(14).forEach(line -> TestMod.LOG.info("[CMP] WRONG {}", line));
            equal(wrong.size(), 0, name + ": chances that don't fit");
        }
    }

    private static void compare(CodexMob entry, Drops drops, Bot bot, String where, int tier, ServerLevel level, BlockPos place, Optional<Range> levels, int kills, boolean withPools, Report report) {
        List<Set<Item>> all = new ArrayList<>();
        try (Watch watch = new Watch()) {
            for (int tries = 0; all.size() < kills && tries < 20 * kills; tries++) {
                List<ItemStack> items = kill(entry, bot, level, place, levels, watch, withPools);
                if (items != null) all.add(items.stream().map(ItemStack::getItem).collect(Collectors.toSet()));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
        }
        judge(entry, drops, where, tier, all, withPools, report);
    }

    /** @param all what every single one of them has dropped */
    static void judge(CodexMob entry, Drops drops, String where, int tier, List<Set<Item>> all, boolean withPools, Report report) {
        int kills = all.size();
        Map<Item, Integer> seen = new HashMap<>();
        List<Source> sources = sources(drops);
        List<List<Source>> clusters = clusters(sources.stream().filter(source -> !source.isPool).toList());
        int[] together = new int[clusters.size()];
        Set<Item> known = sources.stream().flatMap(source -> source.items.stream()).collect(Collectors.toSet());
        drops.lines().stream().filter(line -> line.why().filter(why -> !why.kind().isPlace).isPresent()).forEach(line -> known.add(line.item().getItem()));
        Map<Integer, Integer> pieces = new TreeMap<>();
        Set<Item> ownItems = sources.stream().filter(source -> !source.isPool).flatMap(source -> source.items.stream()).collect(Collectors.toSet());
        for (Set<Item> kinds : all) {
            kinds.forEach(item -> seen.merge(item, 1, Integer::sum));
            for (int i = 0; i < together.length; i++) if (clusters.get(i).stream().anyMatch(source -> kinds.stream().anyMatch(source.items::contains))) together[i]++;
            if (withPools) pieces.merge((int) kinds.stream().filter(item -> !ownItems.contains(item)).count(), 1, Integer::sum);
        }
        String who = entry.id().toString();
        seen.forEach((item, times) -> {
            if (!known.contains(item)) report.wrong.add(who + " at " + where + ", tier " + tier + ", drops " + item + " " + times + " times of " + kills + ", nobody knows about it");
        });
        if (withPools) {
            Drops.Row pool = drops.rows().stream().filter(row -> row.pieces().isPresent()).findFirst().orElse(null);
            if (pool != null) report.table.add(who + ";" + where + ";" + tier + ";pool " + pool.pieces().get() + ";" + pool.items().size() + " items;" + pieces + ";" + kills + ";");
        }
        for (int i = 0; i < together.length; i++) {
            List<Source> cluster = clusters.get(i);
            String name = cluster.stream().map(Source::name).distinct().collect(Collectors.joining(" + "));
            boolean isShared = withPools && cluster.stream().anyMatch(source -> drops.rows().stream().filter(row -> row.pieces().isPresent()).flatMap(row -> row.items().stream()).anyMatch(item -> source.items.contains(item.item().getItem())));
            if (cluster.stream().anyMatch(source -> source.chance.isEmpty()) || isShared) {
                report.unknown++;
                report.table.add(String.format(Locale.ROOT, "%s;%s;%d;%s;%s;%.4f%%;%d;", who, where, tier, name, isShared ? "also in pool" : "-", together[i] * 100.0 / kills, kills));
                continue;
            }
            double none = 1;
            for (Source source : cluster) none *= 1 - source.chance.get();
            report.line(who, where, tier, name, 1 - none, together[i], kills);
        }
        // Single items of a row, as far as there are enough of them to say something.
        for (Drops.Row row : drops.rows()) {
            if (row.pieces().isPresent() || withPools || row.why().isPresent() || row.id().getNamespace().startsWith(TestMod.ID)) continue;
            Map<Item, Double> each = new LinkedHashMap<>();
            for (Drops.Item item : row.items()) if (item.chance().isPresent()) each.merge(item.item().getItem(), item.chance().get(), (a, b) -> a + b);
            each.forEach((item, p) -> {
                if (p * kills >= 8 && sources.stream().filter(source -> source.items.contains(item)).count() == 1 && row.items().stream().filter(one -> one.item().is(item)).count() == 1) report.line(who, where, tier, row.look().name() + " " + item, p, seen.getOrDefault(item, 0), kills);
            });
        }
    }

    private static void mobs(GameTestHelper helper, int which, int tier) {
        CompatTests.Where where = CompatTests.places(helper).get(which);
        List<CompatTests.Where> all = List.of(where);
        where.level().getChunk(where.place());
        DropBook book = book(helper);
        Report report = new Report();
        try (Bot bot = new Bot(where.level(), "LexiLoot", where.place().getCenter())) {
            prepare(bot, tier);
            List<String> wanted = List.of("minecraft:zombie", "minecraft:skeleton", "minecraft:creeper", "minecraft:spider", "minecraft:witch", "minecraft:blaze", "minecraft:wither_skeleton", "minecraft:enderman", "minecraft:piglin_brute", "minecraft:evoker",
                    "minecraft:pillager", "minecraft:cow", "minecraft:magma_cube", "minecraft:ghast", "minecraft:drowned", "mowziesmobs:foliaath", "mowziesmobs:grottol", "cataclysm:koboleton", "alexsmobs:crimson_mosquito", "deeperdarker:shattered", "renegades:warrior");
            for (String id : wanted) {
                CodexMob entry = TestList.codex(helper).get(TestList.id(id)).orElse(null);
                if (entry == null) continue;
                Here here = Here.of(bot.player, entry.type());
                compare(entry, book.of(entry, here).orElseThrow(), bot, where.name(), tier, where.level(), where.place(), here.mobLevel(), KILLS, false, report);
            }
        } finally {
            all.forEach(one -> one.clear().run());
        }
        report.done("loot-mobs-" + which + "-" + tier);
    }

    static DropBook book(GameTestHelper helper) {
        DropBook book = TestList.server(helper).drops();
        book.finish();
        return book;
    }

    static void prepare(Bot bot, int tier) {
        if (APOTHEOSIS) LootWorld.prepare(bot.player, tier);
    }

    private static MobDrops ask(GameTestHelper helper, Bot bot, String mob) {
        CodexMob entry = TestList.codex(helper).get(TestList.id(mob)).orElseThrow();
        return (MobDrops) TestList.server(helper).answer(bot.player, new DropsRequest(entry.key(), DropsRequest.What.DROPS.ordinal(), 0, false)).getFirst();
    }

    private static Optional<Double> row(MobDrops drops, String name) {
        return drops.rows().stream().filter(row -> row.name().equals(name)).findFirst().flatMap(MobDrops.Row::chance);
    }

    /** Side by side with different World Tiers, and with the knowledge by kills switched on. */
    private static void twoPlayers(GameTestHelper helper) {
        book(helper);
        BlockPos place = helper.absolutePos(new BlockPos(0, 1, 0));
        try (Bot low = new Bot(helper.getLevel(), "LexiHaven", place.getCenter()); Bot high = new Bot(helper.getLevel(), "LexiPinnacle", place.getCenter())) {
            prepare(low, 0);
            prepare(high, 4);
            MobDrops first = ask(helper, low, "minecraft:zombie"), second = ask(helper, high, "minecraft:zombie");
            TestMod.LOG.info("[CMP] zombie in haven: {} power {}", first.rows().stream().map(row -> row.name() + " " + row.chance().orElse(-1.0)).toList(), first.power());
            TestMod.LOG.info("[CMP] zombie in pinnacle: {} power {}", second.rows().stream().map(row -> row.name() + " " + row.chance().orElse(-1.0)).toList(), second.power());
            that(!first.here().orElseThrow().worldTier().orElseThrow().equals(second.here().orElseThrow().worldTier().orElseThrow()), "everybody has an own World Tier");
            // Two stacks are never equal, so their texts are compared.
            that(!first.rows().toString().equals(second.rows().toString()), "and gets other numbers");
            Optional<Double> rare = row(first, "lexiscope.row.immersiverpg.unique_jewelry");
            if (rare.isPresent()) that(row(second, "lexiscope.row.immersiverpg.unique_jewelry").orElseThrow() > 2 * rare.get(), "rare things are more likely in Pinnacle: " + rare + " and " + row(second, "lexiscope.row.immersiverpg.unique_jewelry"));
            equal(ask(helper, low, "minecraft:zombie").rows().toString(), first.rows().toString(), "the other player changes nothing");

            Services.PLATFORM.setMobsByKills(true);
            TestList.server(helper).checkSettings();
            MobDrops hidden = ask(helper, low, "minecraft:zombie");
            that(hidden.power().isEmpty() && hidden.lines().isEmpty(), "no Power Level and no drops before the first kill: " + hidden.power());
            that(hidden.rows().stream().allMatch(row -> row.name().isEmpty() && row.icon().isEmpty() && row.note().isEmpty() && row.chance().isEmpty() && row.kinds() == 0 && row.pieces().isEmpty() && !row.isAlsoInPool() && row.why().isEmpty()), "nothing of a hidden row: " + hidden.rows());
            that(!ask(helper, low, "minecraft:wither").rows().isEmpty(), "bosses stay open");
        } finally {
            Services.PLATFORM.setMobsByKills(false);
            TestList.server(helper).checkSettings();
        }
    }

    private static void bosses(GameTestHelper helper, int part, boolean withPools) {
        ServerLevel level = helper.getLevel();
        BlockPos place = helper.absolutePos(new BlockPos(0, 1, 0));
        DropBook book = book(helper);
        Report report = new Report();
        Map<Object, List<?>> before = new HashMap<>();
        if (POOLS && !withPools) {
            before.putAll(Integrations.all());
            Integrations.all().clear();
        }
        try (Bot bot = new Bot(level, "LexiBoss", place.getCenter())) {
            prepare(bot, 1);
            List<CodexMob> bosses = TestList.codex(helper).mobs().stream().filter(mob -> mob.isBoss() && !mob.id().getNamespace().startsWith(TestMod.ID) && !WorldKills.IN_TIME.contains(mob.id().toString())).toList();
            for (int i = part; i < bosses.size(); i += PARTS) {
                CodexMob boss = bosses.get(i);
                Here here = Here.ofBoss(bot.player, boss.type(), List.of(com.drehverschluss.lexiscope.places.Spot.at(level, place)));
                // A row with a table keeps its items, also if they belong to the row of a mod as well.
                if (boss.tier() == 6 && !boss.miniboss() && ModList.get().isLoaded("armory_rpgs")) that(book.of(boss, here).orElseThrow().rows().stream().map(row -> row.look().name()).toList().containsAll(List.of("lexiscope.row.immersiverpg.crystal", "lexiscope.row.immersiverpg.unique", "lexiscope.row.immersiverpg.set_piece")), boss.id() + " has all rows of its tier");
                compare(boss, book.of(boss, here).orElseThrow(), bot, "-", 1, level, place, here.mobLevel(), withPools ? KILLS / 4 : KILLS, withPools, report);
            }
        } finally {
            if (!before.isEmpty()) Integrations.all().putAll(before);
        }
        report.done("loot-bosses-" + part + (withPools ? "-pools" : ""));
    }
}
