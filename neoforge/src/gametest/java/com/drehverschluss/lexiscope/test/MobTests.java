package com.drehverschluss.lexiscope.test;

import com.drehverschluss.lexiscope.places.Spot;
import net.minecraft.network.chat.Component;
import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.client.EntryList;
import com.drehverschluss.lexiscope.client.EntryList.Section;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.EntryKey;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.data.StepFiles;
import com.drehverschluss.lexiscope.drops.DropBook;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.Why;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.DropsRequest;
import com.drehverschluss.lexiscope.network.DropsRequest.What;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobDrops;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.server.CodexServer;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Normal mobs: their list, drops that depend on the place, entries for several mobs, rules, and what players unlock by kills. */
final class MobTests {
    private static final ResourceLocation MARKED = TestList.id("lexiscope_group/marked"), TAGGED = TestList.id("lexiscope_group/tagged"), ZOMBIE = TestList.id("minecraft:zombie");

    private MobTests() {}

    static void register() {
        TestList.add("mobs_every_mob_of_the_game", MobTests::everyMob);
        TestList.add("mobs_list", MobTests::list);
        TestList.add("mobs_drops_at_two_places", MobTests::places);
        TestList.add("mobs_sizes_and_reasons", MobTests::reasons);
        TestList.add("mobs_groups", MobTests::groups);
        TestList.add("mobs_rules", MobTests::rules);
        TestList.add("mobs_rules_with_levels", MobTests::levels);
        TestList.add("mobs_steps", helper -> steps());
        TestList.add("mobs_unlocked_by_kills", MobTests::unlocking);
        TestList.add("mobs_files_broken_ones_only_lose_themselves", helper -> files());
        TestList.add("mobs_texts", helper -> texts());
        TestList.add("mobs_six_hundred_drops_at_once", MobTests::speed);
    }

    private static DropBook book(GameTestHelper helper) {
        DropBook book = TestList.server(helper).drops();
        book.finish();
        return book;
    }

    private static CodexMob entry(GameTestHelper helper, ResourceLocation id) {
        return TestList.codex(helper).get(id).orElseThrow(() -> new IllegalStateException(id + " is missing"));
    }

    private static Here here(ServerLevel level, BlockPos place) {
        level.getChunk(place); // the game only answers for places that are loaded
        return new Here(level, place, Optional.empty(), Optional.empty(), Optional.empty(), 0, true);
    }

    private static ServerLevel nether(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        that(nether != null, "the test server has a Nether");
        return nether;
    }

    private static Drops.Line line(Drops drops, Item item) {
        return drops.lines().stream().filter(line -> line.item().is(item)).findFirst().orElseThrow(() -> new IllegalStateException("no " + item + " in " + drops.lines()));
    }

    private static Drops.Row row(Drops drops, String name) {
        return drops.rows().stream().filter(row -> row.look().name().equals(name)).findFirst().orElseThrow(() -> new IllegalStateException("no " + name + " in " + drops.rows()));
    }

    private static void near(Optional<Double> is, double should, String what) {
        that(is.isPresent() && Math.abs(is.get() - should) < 1e-6, what + ": is " + is + ", should be " + should);
    }

    // ------------------------------------------------------------ list

    private static void everyMob(GameTestHelper helper) {
        List<Line> lines = TestList.server(helper).list().lines(), bosses = Section.BOSSES.of(lines, ScreenTexts::name), mobs = Section.MOBS.of(lines, ScreenTexts::name);
        equal(bosses.size() + mobs.size(), lines.size(), "every entry is in exactly one list");
        List<String> nothing = new ArrayList<>();
        int count = 0;
        for (CodexMob mob : TestList.codex(helper).mobs()) {
            if (!mob.id().getNamespace().equals("minecraft")) continue;
            count++;
            long inBosses = bosses.stream().filter(line -> line.key() == mob.key()).count(), inMobs = mobs.stream().filter(line -> line.key() == mob.key()).count();
            equal(inBosses + " " + inMobs, mob.isBoss() ? "1 0" : "0 1", "lists of " + mob.id());
            that(mob.kind() != MobKind.SPECIAL, mob.id() + " has a usual kind");
            that(TestList.server(helper).strength(mob, helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null).isPresent(), mob.id() + " has values");
            Drops drops = book(helper).of(mob).orElseThrow();
            that(!drops.uses().isEmpty(), mob.id() + " has a table");
            if (drops.lines().isEmpty()) nothing.add(mob.id().getPath());
            drops.lines().forEach(line -> TestMod.LOG.info("MOBDROP {} | {} | {} | {} | makes {} | {} {}", mob.id().getPath(), line.item().getItem(), line.chance().map(p -> String.format(Locale.ROOT, "%.2f%%", p * 100)).orElse("-"), line.amount(),
                    line.made().items().size(), line.why().map(ScreenTexts::why).orElse(""), line.variants()));
        }
        equal(count, 80, "mobs of the game");
        TestMod.LOG.info("Mobs of the game without drops: {}", nothing);
        equal(nothing, List.of("allay", "armadillo", "axolotl", "bat", "bee", "camel", "endermite", "frog", "goat", "ocelot", "silverfish", "sniffer", "tadpole", "vex", "villager", "wandering_trader", "wolf"), "mobs without drops");
    }

    private static void list(GameTestHelper helper) {
        List<Line> mobs = Section.MOBS.of(TestList.server(helper).list().lines(), ScreenTexts::name);
        equal(mobs.stream().limit(2).map(ScreenTexts::name).toList(), List.of("Marked undead", "Tagged cows"), "special entries first");
        List<String> names = mobs.stream().skip(2).map(ScreenTexts::name).toList();
        equal(names, names.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), "then by name");
        equal(Section.MOBS.choices(mobs), List.of(new EntryList.All(), new EntryList.Kind(MobKind.HOSTILE), new EntryList.Kind(MobKind.ANIMALS), new EntryList.Kind(MobKind.WATER), new EntryList.Kind(MobKind.SPECIAL)), "kinds");
        List<Line> usual = mobs.stream().filter(line -> line.special().isEmpty() && line.kind() != MobKind.WATER).toList();
        equal(Section.MOBS.choices(usual).size(), 3, "kinds without mobs are missing");
        equal(EntryList.shown(mobs, new EntryList.Kind(MobKind.SPECIAL), "farm", false, line -> false, ScreenTexts::name).stream().map(Line::id).toList(), List.of(TAGGED), "filter and name of the mod");
        equal(entry(helper, TestList.id("refused")).kind(), MobKind.WATER, "a tag decides");
        equal(entry(helper, TestList.id("six_b")).kind(), MobKind.HOSTILE, "a tag decides");
        that(mobs.stream().allMatch(line -> line.steps().isEmpty()), "everything is open as long as nobody changes the setting");
    }

    // ------------------------------------------------------------ places

    private static void places(GameTestHelper helper) {
        CodexMob mob = entry(helper, TestList.id("six_c"));
        BlockPos place = helper.absolutePos(BlockPos.ZERO), below = new BlockPos(0, 64, 0);
        Drops over = book(helper).of(mob, here(helper.getLevel(), place)).orElseThrow(), nether = book(helper).of(mob, here(nether(helper), below)).orElseThrow();
        that(over.asksPlace() && nether.asksPlace(), "depends on the place");
        near(line(over, Items.APPLE).chance(), 1, "alone in the pool");
        near(line(nether, Items.APPLE).chance(), 0.75, "with a blaze rod beside it");
        equal(line(over, Items.BLAZE_ROD).why().map(ScreenTexts::why), Optional.of("Only in The Nether"), "not here");
        near(line(nether, Items.BLAZE_ROD).chance(), 0.25, "in the Nether");
        near(line(over, Items.BREAD).chance(), 0.3, "in the overworld");
        equal(line(nether, Items.BREAD).why().orElseThrow().kind(), Why.Kind.DIMENSION, "not in the Nether");
        equal(line(over, Items.CACTUS).why().orElseThrow(), new Why(Why.Kind.BIOME, List.of("minecraft:desert", "minecraft:badlands")), "one of two biomes");
        equal(line(over, Items.COMPASS).why().map(ScreenTexts::why), Optional.of("Only in Stronghold"), "in no structure");
        equal(line(over, Items.COAL).why().orElseThrow().kind(), Why.Kind.PLACE, "everywhere but here");
        near(line(nether, Items.COAL).chance(), 1, "not in the overworld");
        equal(line(over, Items.CLOCK).why().map(ScreenTexts::why), Optional.of("Only in The End"), "where the mob is");
        that(line(over, Items.SPONGE).chance().isEmpty() && line(over, Items.SPONGE).why().isEmpty(), "the sky is another one at every spot");
        equal(line(over, Items.LEAD).why().orElseThrow().kind(), Why.Kind.LIGHTNING, "lightning");
        that(!book(helper).of(entry(helper, ZOMBIE), here(helper.getLevel(), place)).orElseThrow().lines().isEmpty(), "zombie");
        that(!book(helper).of(entry(helper, TestList.id("minecraft:cow")), here(helper.getLevel(), place)).orElseThrow().asksPlace(), "a cow is the same everywhere");
        DropTests.RealKills kills = new DropTests.RealKills();
        kills.compare(mob, over, helper.getLevel(), place);
        kills.compare(mob, nether, nether(helper), below);
        kills.done(6);
    }

    private static void reasons(GameTestHelper helper) {
        Drops creeper = book(helper).of(entry(helper, TestList.id("minecraft:creeper"))).orElseThrow(), magma = book(helper).of(entry(helper, TestList.id("minecraft:magma_cube"))).orElseThrow();
        equal(line(creeper, Items.MUSIC_DISC_CAT).why().map(ScreenTexts::why), Optional.of("If a skeleton kills it"), "music discs");
        equal(line(magma, Items.PEARLESCENT_FROGLIGHT).why().map(ScreenTexts::why), Optional.of("If a warm frog kills it"), "froglight");
        equal(line(book(helper).of(entry(helper, TestList.id("minecraft:turtle"))).orElseThrow(), Items.BOWL).why().map(ScreenTexts::why), Optional.of("If lightning kills it"), "bowl");
        Drops slime = book(helper).of(entry(helper, TestList.id("minecraft:slime"))).orElseThrow(), sheep = book(helper).of(entry(helper, TestList.id("minecraft:sheep"))).orElseThrow();
        near(line(slime, Items.SLIME_BALL).chance(), 2 / 3.0, "slime balls");
        equal(line(slime, Items.SLIME_BALL).variants(), List.of("lexiscope.size.small"), "only small ones");
        equal(line(sheep, Items.BLACK_WOOL).variants(), List.of("color.minecraft.black"), "black wool");
        equal(line(sheep, Items.MUTTON).variants(), List.of(), "every sheep has meat");
        that(!sheep.asksPlace(), "no place in it");
    }

    // ------------------------------------------------------------ groups

    private static Mob mob(ServerLevel level, EntityType<? extends Mob> type, Vec3 place, Consumer<Mob> change) {
        Mob mob = type.create(level);
        mob.moveTo(place);
        mob.setNoAi(true);
        change.accept(mob);
        level.addFreshEntity(mob);
        return mob;
    }

    private static void groups(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CodexServer server = TestList.server(helper);
        CodexMob marked = entry(helper, MARKED), tagged = entry(helper, TAGGED);
        equal(GroupFiles.current().broken().stream().map(one -> one.file().getPath()).toList(), List.of("lexiscope/groups/broken.json"), "only this file is broken, a missing mod is none");
        equal(marked.kind() + " " + marked.type() + " " + marked.modName(), "SPECIAL " + EntityType.WITHER_SKELETON + " Lexiscope Tests", "entry");
        equal(tagged.modName(), "Farm", "the file names the mod");
        Vec3 place = helper.absolutePos(new BlockPos(0, 2, 0)).getCenter();
        List<Mob> made = new ArrayList<>();
        try (Bot bot = new Bot(level, "LexiGroups", place)) {
            List<Object[]> kills = List.of(new Object[] {EntityType.ZOMBIE, (Consumer<Mob>) mob -> mob.getPersistentData().putBoolean("lexi.boss", true)}, new Object[] {EntityType.ZOMBIE, (Consumer<Mob>) mob -> mob.getPersistentData().putBoolean("lexi.boss", false)},
                    new Object[] {EntityType.ZOMBIE, (Consumer<Mob>) mob -> {}}, new Object[] {EntityType.COW, (Consumer<Mob>) mob -> mob.getPersistentData().putBoolean("lexi.boss", true)}, new Object[] {EntityType.COW, (Consumer<Mob>) mob -> mob.addTag("lexi_gold")});
            for (Object[] one : kills) {
                @SuppressWarnings("unchecked") Mob mob = mob(level, (EntityType<? extends Mob>) one[0], place, (Consumer<Mob>) one[1]);
                made.add(mob);
                Bot.hit(mob, level.damageSources().playerAttack(bot.player), 1000);
            }
            equal(server.progress(bot.id(), MARKED).kills() + " " + server.progress(bot.id(), TAGGED).kills() + " " + server.progress(bot.id(), ZOMBIE).kills(), "1 1 3", "every entry counts its own, the mob itself as well");
            that(server.tracker().takeNews(bot.id()).containsAll(List.of(MARKED, TAGGED)), "the player hears of it");
            Mob killer = mob(level, EntityType.ZOMBIE, place, mob -> mob.getPersistentData().putInt("lexi.boss", 1));
            made.add(killer);
            Bot.hit(bot.player, level.damageSources().mobAttack(killer), 1000);
            equal(server.progress(bot.id(), MARKED).deaths(), 1, "deaths");
            server.tracker().reset(bot.id(), MARKED);
            equal(server.progress(bot.id(), MARKED).kills() + " " + server.progress(bot.id(), ZOMBIE).kills(), "0 3", "reset of one entry");

            MobDetails details = server.answer(bot.player, new MobRequest(marked.key(), false)).orElseThrow();
            that(details.strength().isEmpty(), "nobody can measure several mobs at once");
            book(helper);
            MobDrops drops = (MobDrops) server.answer(bot.player, new DropsRequest(marked.key(), What.DROPS.ordinal(), 0, false)).getFirst();
            that(drops.lines().isEmpty(), "no drops of its own");
            equal(drops.rows().stream().map(MobDrops.Row::name).toList(), List.of("lexiscope.row.lexiscope_tests.unique", "Crystal"), "rows of its source");
            near(Optional.of((double) Math.round(drops.rows().getFirst().chance().orElseThrow() * 1e6) / 1e6), 0.0012, "chance of its source");
            that(server.answer(bot.player, new MobRequest(EntryKey.group(2), false)).isEmpty(), "no such entry");
        } finally {
            made.forEach(Mob::discard);
        }
        Line line = server.list().lines().stream().filter(one -> one.id().equals(MARKED)).findFirst().orElseThrow();
        equal(line.special().orElseThrow(), new CodexList.Special(0, MARKED, "Marked undead", "Appears at night, very rarely", ""), "in the list");
    }

    // ------------------------------------------------------------ rules

    private static void rules(GameTestHelper helper) {
        equal(RuleFiles.current().broken().size(), 2, "rows that can't be used: " + RuleFiles.current().broken());
        CodexMob zombie = entry(helper, ZOMBIE);
        Drops over = book(helper).of(zombie, here(helper.getLevel(), helper.absolutePos(BlockPos.ZERO))).orElseThrow(), nether = book(helper).of(zombie, here(nether(helper), new BlockPos(0, 64, 0))).orElseThrow();
        equal(over.rows().stream().map(row -> row.look().name()).toList(), List.of("Gear", "lexiscope.row.lexiscope_tests.unique", "Crystal", "Dungeon loot", "Nether loot"), "rows in their order");
        equal(nether.rows().stream().map(row -> row.look().name()).toList(), over.rows().stream().map(row -> row.look().name()).toList(), "the same rows everywhere");
        near(row(over, "Gear").chance(), 0.005, "gear");
        near(row(over, "Gear").items().getFirst().chance(), 0.005 / 3, "one of three stones");
        near(row(over, "lexiscope.row.lexiscope_tests.unique").chance(), 0.00008, "unique");
        near(row(over, "lexiscope.row.lexiscope_tests.unique").items().getFirst().chance(), 0.00002, "one of four gems");
        equal(row(over, "Crystal").why().map(ScreenTexts::why), Optional.of("From level 50"), "nobody knows levels here");
        equal(row(over, "Crystal").items().size(), 3, "what could come");
        equal(row(over, "Dungeon loot").why().map(ScreenTexts::why), Optional.of("Only in dungeons"), "the words of the file");
        equal(row(over, "Nether loot").why().map(ScreenTexts::why), Optional.of("Only in The Nether"), "words of its own");
        that(row(over, "Nether loot").chance().isEmpty() && row(over, "Nether loot").items().size() == 4, "no number, but the items");
        near(row(nether, "Nether loot").chance(), 0.5, "in the Nether");
        near(row(nether, "Nether loot").items().getFirst().chance(), 0.125, "one of four in the Nether");
        that(over.asksPlace(), "depends on the place");
        for (String other : List.of("minecraft:cow", "minecraft:cod", "minecraft:wither")) equal(book(helper).of(entry(helper, TestList.id(other))).orElseThrow().rows(), List.of(), "no rules for " + other);
    }

    /** A source that knows levels, a World Tier and the zone. */
    private static void levels(GameTestHelper helper) {
        StrengthSource source = new StrengthSource() {
            @Override
            public String name() {
                return "Test";
            }

            @Override
            public Optional<Range> levels(Mob mob, Spot spot, @Nullable ServerPlayer player) {
                return Optional.of(new Range(45, 55));
            }

            @Override
            public OptionalInt worldTier(ServerPlayer player) {
                return OptionalInt.of(4);
            }

            @Override
            public Optional<Component> worldTierName(int tier) {
                return tier == 4 ? Optional.of(Component.literal("Summit")) : Optional.empty();
            }

            @Override
            public Optional<Component> zone(Mob mob, Spot spot) {
                return Optional.of(Component.literal("\uD833\uDEE2 Dungeon 5"));
            }

            @Override
            public List<Bonus> bonuses(Mob mob, Situation now) {
                return List.of();
            }
        };
        StrengthSources.add(source);
        try (Bot bot = new Bot(helper.getLevel(), "LexiLevels", helper.absolutePos(BlockPos.ZERO).getCenter())) {
            Here here = Here.of(bot.player, EntityType.ZOMBIE);
            equal(here.mobLevel() + " " + here.worldTier(), Optional.of(new Range(45, 55)) + " " + Optional.of(4), "here");
            Drops drops = book(helper).of(entry(helper, ZOMBIE), here).orElseThrow();
            near(row(drops, "lexiscope.row.lexiscope_tests.unique").chance(), 0.00016, "twice as likely from World Tier 1 on");
            that(row(drops, "Crystal").why().isEmpty() && row(drops, "Crystal").chance().isEmpty(), "only some of the levels are high enough, so no number");
            equal(ScreenTexts.here(here.view(), Locale.US), "Here: Overworld, Plains, Dungeon 5, level 45–55, World Tier Summit.", "the line above the rows");
        } finally {
            StrengthSources.remove(source);
        }
    }

    // ------------------------------------------------------------ unlocking

    private static void steps() {
        List<Integer> hostile = List.of(1, 20, 50, 100), animals = List.of(1, 5);
        equal(StepFiles.of(MobKind.HOSTILE), hostile, "hostile");
        equal(StepFiles.of(MobKind.ANIMALS), animals, "animals");
        equal(StepFiles.of(MobKind.WATER), List.of(2, 3), "a later data pack wins");
        int[] kills = {0, 1, 19, 20, 50, 99, 100, 5000}, open = {0, 1, 1, 2, 3, 3, 4, 4};
        for (int i = 0; i < kills.length; i++) equal(Steps.open(hostile, kills[i]), open[i], kills[i] + " kills");
        equal(Steps.open(animals, 4) + " " + Steps.open(animals, 5), "1 4", "the last number counts for the rest");
        equal(Steps.open(List.of(), 0), Steps.EVERYTHING, "without steps");
        equal(Steps.next(hostile, 62) + " " + Steps.next(hostile, 0) + " " + Steps.next(hostile, 100), "100 1 0", "next step");
        equal(Steps.last(animals), 5, "last step");
    }

    private record Answers(MobDetails details, MobDrops drops) {
        static Answers of(CodexServer server, Bot bot, int mob, boolean all) {
            return new Answers(server.answer(bot.player, new MobRequest(mob, all)).orElseThrow(), (MobDrops) server.answer(bot.player, new DropsRequest(mob, What.DROPS.ordinal(), 0, all)).getFirst());
        }

        @Override
        public String toString() {
            return (details.strength().isPresent() ? "strength " : "") + (drops.lines().isEmpty() ? "" : "drops ") + drops.rows().stream().map(row -> row.name().isEmpty() && row.icon().isEmpty() && row.chance().isEmpty() && row.kinds() == 0 && row.why().isEmpty() && row.note().isEmpty() ? "?" : "!").reduce("", String::concat);
        }
    }

    /** Nothing that is hidden may ever leave the server. */
    private static void unlocking(GameTestHelper helper) {
        book(helper);
        CodexServer server = TestList.server(helper);
        int zombie = entry(helper, ZOMBIE).key(), dragon = EntryKey.of(EntityType.ENDER_DRAGON);
        Vec3 place = helper.absolutePos(new BlockPos(0, 2, 0)).getCenter();
        that(!Services.PLATFORM.mobsByKills(), "off by default");
        try (Bot bot = new Bot(helper.getLevel(), "LexiKills", place); Bot other = new Bot(helper.getLevel(), "LexiOther", place)) {
            equal(Answers.of(server, bot, zombie, false).toString(), "strength drops !!!!!", "everything without the setting");
            Services.PLATFORM.setMobsByKills(true);
            server.checkSettings();
            equal(server.list().lines().stream().filter(line -> line.key() == zombie).findFirst().orElseThrow().steps(), List.of(1, 20, 50, 100), "the list has the steps");
            equal(server.list().lines().stream().filter(line -> line.id().equals(MARKED)).findFirst().orElseThrow().steps(), List.of(1, 2, 5, 10), "steps of the file");
            equal(Answers.of(server, bot, zombie, false).toString(), "?????", "nothing without a kill");
            equal(Answers.of(server, bot, dragon, false).toString(), "strength drops ", "bosses stay open");
            that(!server.answer(bot.player, new MobRequest(zombie, false)).orElseThrow().places().list().isEmpty(), "the place is always there");
            for (DropsRequest forged : List.of(new DropsRequest(zombie, What.MADE.ordinal(), 0, false), new DropsRequest(zombie, What.ROW.ordinal(), 0, false), new DropsRequest(zombie, What.ROW.ordinal(), 1, true), new DropsRequest(zombie, What.TABLES.ordinal(), 0, true)))
                equal(server.answer(bot.player, forged), List.of(), "forged: " + forged);
            equal(Answers.of(server, bot, zombie, true).toString(), "?????", "asking for everything is only for operators");

            Mob scanned = mob(helper.getLevel(), EntityType.ZOMBIE, place, mob -> mob.getPersistentData().putBoolean("lexi.boss", true));
            server.unlock(bot.player, scanned);
            scanned.discard();
            equal(Answers.of(server, bot, zombie, false).toString(), "strength ?????", "a scanner is worth one kill");
            equal(server.progress(bot.id(), ZOMBIE).kills(), 0, "but it is none");
            that(server.tracker().takeNews(bot.id()).containsAll(List.of(ZOMBIE, MARKED)), "the player hears of it");

            String[] should = {"strength drops ?????", "strength drops !??!!", "strength drops !!!!!"};
            int[] kills = {20, 50, 100};
            for (int i = 0; i < kills.length; i++) {
                server.tracker().setKills(bot.id(), ZOMBIE, kills[i]);
                server.tracker().joined(bot.player);
                equal(server.progress(bot.id(), ZOMBIE).kills(), kills[i], "kills, also after joining again");
                equal(Answers.of(server, bot, zombie, false).toString(), should[i], kills[i] + " kills");
                equal(server.answer(bot.player, new DropsRequest(zombie, What.ROW.ordinal(), 1, false)).isEmpty(), kills[i] < 100, "items of a rare row after " + kills[i]);
            }
            equal(Answers.of(server, other, zombie, false).toString(), "?????", "everybody alone");
            other.player.setGameMode(GameType.CREATIVE);
            equal(Answers.of(server, other, zombie, false).toString(), "strength drops !!!!!", "in creative mode everything");
        } finally {
            Services.PLATFORM.setMobsByKills(false);
            server.checkSettings();
        }
        that(server.list().lines().stream().allMatch(line -> line.steps().isEmpty()), "open again");
    }

    // ------------------------------------------------------------ files and texts

    private static void files() {
        List<String> broken = List.of("", "{", "{\"hostile\": 5}", "{\"hostile\": []}", "{\"hostile\": [5, 1]}", "{\"hostile\": [0]}", "{\"hostile\": [1, 2, 3, 4, 5]}", "{\"monsters\": [1]}");
        List<com.drehverschluss.lexiscope.data.EntryFiles.Source> sources = new ArrayList<>();
        broken.forEach(json -> sources.add(new com.drehverschluss.lexiscope.data.EntryFiles.Source(TestList.id("one"), "pack", json)));
        sources.add(new com.drehverschluss.lexiscope.data.EntryFiles.Source(TestList.id("two"), "pack", "{\"animals\": [0, 3]}"));
        StepFiles.Loaded steps = StepFiles.read(sources, List.of());
        equal(steps.broken().size() + " " + steps.steps(), broken.size() + " {ANIMALS=[0, 3]}", "steps: " + steps.broken());
        java.util.Map<ResourceLocation, String> rules = java.util.Map.of(TestList.id("lexiscope/drop_rules/a.json"), "[]", TestList.id("lexiscope/drop_rules/b.json"),
                "{\"rows\": [{\"id\": \"a\", \"chance\": {\"normal\": 2}, \"table\": \"a:b\"}, {\"id\": \"b\", \"chance_of\": \"nobody\", \"table\": \"a:b\"}, {\"id\": \"c\", \"places\": [{\"chance\": 1}], \"table\": \"a:b\"}, {\"id\": \"d\", \"chance\": {\"x\": 1}, \"table\": \"a:b\"}]}");
        RuleFiles.Loaded loaded = RuleFiles.read(rules, List.of());
        equal(loaded.broken().size(), 4, "a whole file and three rows: " + loaded.broken());
        equal(loaded.files().getFirst().content().rows().stream().map(RuleFiles.Rule::id).toList(), List.of("d"), "the good row stays");
    }

    private static void texts() {
        Locale english = Locale.US, german = Locale.GERMANY;
        equal(List.of(ScreenTexts.rare(0.00008, english), ScreenTexts.rare(0.00008, german), ScreenTexts.rare(0.005, english), ScreenTexts.rare(0.01, english), ScreenTexts.rare(0.025, english), ScreenTexts.rare(1, english)),
                List.of("1 in 12,500", "1 in 12.500", "1 in 200", "1%", "2.5%", "100%"), "small chances");
        equal(ScreenTexts.why(new Why(Why.Kind.BIOME, List.of("minecraft:desert", "minecraft:badlands", "minecraft:swamp"))), "Only in Desert, Badlands and 1 more", "many biomes");
        equal(ScreenTexts.whyAll(new Why(Why.Kind.BIOME, List.of("minecraft:desert", "minecraft:badlands", "minecraft:swamp"))), List.of("Desert", "Badlands", "Swamp"), "all of them in the hover text");
        equal(ScreenTexts.why(new Why(Why.Kind.STRUCTURE, List.of("#some_mod:old_ruins"))), "Only in Old Ruins", "a tag");
        equal(ScreenTexts.why(new Why(Why.Kind.KILLER, List.of("minecraft:zombie"))), "If Zombie kills it", "another mob");
    }

    private static void speed(GameTestHelper helper) {
        CodexMob zombie = entry(helper, ZOMBIE);
        Here here = here(helper.getLevel(), helper.absolutePos(BlockPos.ZERO));
        DropBook book = book(helper);
        long start = System.nanoTime();
        for (int i = 0; i < 600; i++) book.of(zombie, here);
        double each = (System.nanoTime() - start) / 600 / 1e6;
        TestMod.LOG.info("Drops of one zombie for a place: {} ms", String.format(Locale.ROOT, "%.3f", each));
        that(each < 20, "far too slow: " + each + " ms");
    }
}
