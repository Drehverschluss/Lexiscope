package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.ClientQuests;
import com.drehverschluss.lexiscope.client.QuestViewer;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.MobEntry;
import com.drehverschluss.lexiscope.drops.DropCheck;
import com.drehverschluss.lexiscope.drops.Finding;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Clue;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.quests.QuestBook;
import com.drehverschluss.lexiscope.quests.QuestBook.Entry;
import com.drehverschluss.lexiscope.quests.Quests;
import com.drehverschluss.lexiscope.quests.Quests.Count;
import com.drehverschluss.lexiscope.quests.ServerQuests;
import com.drehverschluss.lexiscope.server.CodexServer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.ModList;

/** Which quest belongs to which mob, with a book that only exists in here. With FTB Quests and its book in the test run also with the real one. */
final class QuestTests {
    private QuestTests() {}

    static void register() {
        TestList.add("quests_which_one_comes_first", helper -> choice());
        TestList.add("quests_names_and_numbers", helper -> texts());
        TestList.add("quests_page", helper -> page());
        TestList.add("quests_of_hidden_bosses", helper -> ScanTests.with(helper, QuestTests::hidden));
        TestList.add("quests_check", QuestTests::check);
        if (ModList.get().isLoaded("ftbquests")) TestList.add("quests_book_of_the_pack", QuestTests::pack);
    }

    /** What the other mod would have. Letters say how a quest is: h hidden, l locked, d done, w reward waiting, r repeatable. */
    private static final class Book implements QuestBook {
        private final Map<String, String> states = new LinkedHashMap<>();
        private final Map<String, EntityType<?>> mobs = new LinkedHashMap<>();

        Book with(String id, EntityType<?> mob, String state) {
            states.put(id, state);
            if (mob != null) mobs.put(id, mob);
            return this;
        }

        private Entry quest(String id) {
            return new One(this, id);
        }

        @Override
        public boolean isEmpty() {
            return states.isEmpty();
        }

        @Override
        public Optional<Entry> byId(String id) {
            return states.containsKey(id) ? Optional.of(quest(id)) : Optional.empty();
        }

        @Override
        public List<Entry> toKill(EntityType<?> mob) {
            return states.keySet().stream().filter(id -> mobs.get(id) == mob).map(this::quest).toList();
        }
    }

    private record One(Book book, String id) implements Entry {
        private boolean is(String letter) {
            return book.states.get(id).contains(letter);
        }

        @Override
        public boolean isVisible() {
            return !is("h");
        }

        @Override
        public boolean isLocked() {
            return is("l");
        }

        @Override
        public boolean isDone() {
            return is("d") || is("w");
        }

        @Override
        public boolean isWaiting() {
            return is("w");
        }

        @Override
        public boolean isRepeatable() {
            return is("r");
        }
    }

    private static String ids(List<Entry> quests) {
        return quests.stream().map(Entry::id).collect(Collectors.joining(" "));
    }

    /** The quests of the wither: what is found, what shows, and what is first. */
    private static String wither(Book book, String... named) {
        List<Entry> all = Quests.of(book, EntityType.WITHER, List.of(named)), visible = Quests.visible(all);
        return ids(all) + " | " + ids(visible) + " | " + Quests.first(visible).map(Entry::id).orElse("-");
    }

    private static void choice() {
        EntityType<?> wither = EntityType.WITHER;
        equal(wither(new Book()), " |  | -", "no quest");
        equal(wither(new Book().with("a", EntityType.ZOMBIE, "").with("b", wither, "")), "b | b | b", "only its own");
        equal(wither(new Book().with("a", wither, "d").with("b", wither, "r").with("c", wither, "l").with("d", wither, "")), "a b c d | a b c d | d", "an open one first");
        equal(wither(new Book().with("a", wither, "d").with("b", wither, "r").with("c", wither, "l")), "a b c | a b c | c", "then one that comes later");
        equal(wither(new Book().with("a", wither, "r").with("b", wither, "w")), "a b | a b | a", "then the first one of the book");
        equal(wither(new Book().with("a", wither, "h").with("b", wither, "d")), "a b | b | b", "what is hidden does not count");
        equal(wither(new Book().with("a", wither, "h")), "a |  | -", "and is as good as not there");
        Book named = new Book().with("a", wither, "").with("x", null, "d").with("y", null, "");
        equal(wither(named, "x"), "x | x | x", "a file goes first");
        equal(wither(named, "x", "gone", "y", "x"), "x y | x y | y", "with several, each one once");
        equal(wither(named, "gone"), "a | a | a", "an id that does not exist changes nothing");
        equal(wither(new Book().with("a", wither, "").with("x", null, "h"), "x"), "x |  | -", "if the one of the file is hidden there is no other one");

        Book many = new Book().with("a", null, "d").with("b", null, "w").with("c", null, "").with("d", null, "l").with("e", null, "hd").with("f", null, "r").with("g", null, "rd");
        List<Entry> twice = Stream.of("a", "b", "c", "d", "e", "f", "g", "a", "c").map(id -> many.byId(id).orElseThrow()).toList();
        equal(Quests.count(twice), new Count(2, 4), "every visible one once, no bounties");
    }

    private static void texts() {
        equal(ScreenTexts.oneLine(Component.literal("§cRed §kmagic\n  \ttwo \uE001lines ").append(Component.literal("§")).append(Component.literal("lbold"))), "Red magic two lines bold", "no colors, no breaks, no pictures of other fonts");
        equal(ScreenTexts.oneLine(Component.literal(" §a§r ")), "–", "never empty");
        equal(Stream.of(1L, 59L, 60L, 61L, 3600L, 3601L, 47 * 3600L, 48 * 3600L, 100 * 3600L).map(ScreenTexts::duration).toList(), List.of("1 s", "59 s", "1 min", "2 min", "1 h", "2 h", "47 h", "2 days", "5 days"), "never too early");
        BossSteps late = new BossSteps(Map.of(BossSteps.Step.APPEARS, 3));
        equal(List.of(ScreenTexts.appearsHint(Line.hidden(0, 1, new Clue(3, true)), BossSteps.USUAL), ScreenTexts.appearsHint(Line.hidden(0, 1, new Clue(0, true)), late), ScreenTexts.appearsHint(Line.hidden(0, 1, new Clue(1, false)), late),
                ScreenTexts.appearsHint(Line.hidden(0, 1, new Clue(3, false)), late), ScreenTexts.appearsHint(Line.hidden(0, 1, new Clue(0, false)), late)), List.of("Scan its structure with a structure scanner.", "Scan its structure with Structure Scanner 3 or better.",
                "Use a danger scanner when you meet it.", "Use Danger Scanner 3 or better when you meet it.", "No danger scanner works there. A victory shows it."), "what helps to see the quest");
    }

    /** Always the same book. */
    private static final class Viewer implements QuestViewer {
        private Book book = new Book();
        private boolean isGone, isBroken;

        @Override
        public Optional<QuestBook> book() {
            if (isBroken) throw new NoSuchMethodError("thrown on purpose by the test");
            return isGone ? Optional.empty() : Optional.of(book);
        }

        @Override
        public Page page(Entry quest) {
            return new Page(quest.id(), "", State.OPEN, Before.NOTHING, false, Optional.empty(), List.of(), List.of());
        }

        @Override
        public boolean open(Entry quest) {
            return quest.id().equals("a");
        }

        @Override
        public void left() {
            isGone = true;
        }
    }

    private static String view(Line entry, List<Line> all, String chosen) {
        return ClientQuests.view(entry, all, chosen).map(view -> view.page().map(page -> page.name() + view.number()).orElse("-") + " of " + view.quests().size() + (view.waiting() ? " waiting" : "") + (view.othersWait() ? " elsewhere" : "")
                + ", next " + view.next().map(Entry::id).orElse("-") + ", " + view.tier().done() + "/" + view.tier().all()).orElse("no tab");
    }

    private static Line boss(EntityType<?> type, int tier, String... quests) {
        Line line = ScreenTests.boss(type, tier, 0, "Minecraft", null);
        return new Line(type, true, false, tier, 0, line.kind(), "Minecraft", Optional.empty(), Optional.empty(), List.of(), Optional.empty(), false, Optional.empty(), 0, List.of(quests));
    }

    private static void page() {
        Line wither = boss(EntityType.WITHER, 2), dragon = boss(EntityType.ENDER_DRAGON, 2, "x"), warden = boss(EntityType.WARDEN, 1), loose = boss(EntityType.ELDER_GUARDIAN, 0), secret = Line.hidden(0, 2, new Clue(1, true));
        List<Line> all = List.of(wither, dragon, warden, loose, secret);
        Viewer viewer = new Viewer();
        try {
            equal(view(wither, all, null), "no tab", "without a mod with quests");
            ClientQuests.set(viewer);
            equal(view(wither, all, null), "no tab", "with an empty book");
            viewer.book.with("a", EntityType.WITHER, "").with("b", EntityType.WITHER, "w").with("x", null, "d").with("c", EntityType.WARDEN, "h").with("e", EntityType.ELDER_GUARDIAN, "r");
            equal(view(wither, all, null), "a1 of 2 waiting elsewhere, next b, 2/3", "the open one, and a reward in the other one");
            equal(view(wither, all, "b"), "b2 of 2 waiting, next a, 2/3", "the chosen one");
            equal(view(wither, all, "gone"), "a1 of 2 waiting elsewhere, next b, 2/3", "the chosen one is not there any more");
            equal(view(dragon, all, null), "x1 of 1, next -, 2/3", "by its file");
            equal(view(warden, all, null), "- of 0, next -, 0/0", "a hidden one is not even counted");
            equal(view(loose, all, null), "e1 of 1, next -, 0/0", "without a tier");
            equal(view(secret, all, "a"), "- of 0, next -, 2/3", "a boss nobody has found only has its tier");
            viewer.book.states.put("a", "d");
            equal(view(wither, all, "a"), "a1 of 2 waiting elsewhere, next b, 3/3", "it stays when it is done");
            that(ClientQuests.open(viewer.book.quest("a")) && !ClientQuests.open(viewer.book.quest("b")), "opening says if it worked");

            ClientCodex.receive(new CodexList(all, Optional.empty(), false, Map.of(2, new Count(1, 4), 3, new Count(0, 1))));
            equal(view(secret, all, null), "- of 0, next -, 4/7", "with what the server has counted");
            ClientCodex.left();
            equal(ClientCodex.hiddenQuests(2), Count.NONE, "forgotten");
            equal(view(wither, all, null), "no tab", "nothing of the world before");
            viewer.isGone = false;
            viewer.isBroken = true;
            equal(view(wither, all, null), "no tab", "an error of the other mod");
            viewer.isBroken = false;
            equal(view(wither, all, null), "no tab", "only once, then it is not asked again");
        } finally {
            ClientQuests.set(null);
            ClientCodex.left();
        }
    }

    /** The server counts for bosses the player has not found, and says nothing else about them. */
    private static void hidden(ScanTests.Run run) {
        CodexServer server = run.server();
        int tier = server.codex().mobs().stream().filter(mob -> mob.isBoss() && mob.tier() > 0).mapToInt(CodexMob::tier).findFirst().orElseThrow();
        List<CodexMob> bosses = server.codex().mobs().stream().filter(mob -> mob.isBoss() && mob.tier() == tier).toList();
        EntityType<?> type = bosses.getFirst().type();
        Book book = new Book().with("SECRET_A", type, "").with("SECRET_B", type, "w").with("SECRET_C", type, "h").with("SECRET_D", type, "r");
        try (Bot bot = new Bot(run.helper().getLevel(), "LexiQuest", run.place())) {
            equal(server.list(bot.player).hiddenQuests(), Map.of(), "without quests");
            ServerQuests.set((one, player) -> Optional.of(book));
            bot.received();
            server.tellNews(bot.player);
            CodexList list = (CodexList) bot.received().stream().filter(CodexList.class::isInstance).findFirst().orElseThrow();
            equal(list.hiddenQuests(), Map.of(tier, new Count(1, 2)), "the quests of hidden bosses, tier " + tier);
            equal(TestList.overTheWire(run.helper(), CodexList.STREAM_CODEC, list, 10_000), list, "over the wire");
            that(!list.toString().contains("SECRET"), "no id of a quest");
            server.tellNews(bot.player);
            equal(bot.received(), List.of(), "only again if something is different");
            book.states.put("SECRET_A", "d");
            server.tellNews(bot.player);
            equal(((CodexList) bot.received().getFirst()).hiddenQuests(), Map.of(tier, new Count(2, 2)), "somebody of the team has done one");
            server.tracker().setKills(bot.id(), bosses.getFirst().id(), 1);
            server.tellNews(bot.player);
            equal(server.list(bot.player).hiddenQuests(), Map.of(), "a boss the player knows is counted on the client");
            ServerQuests.set((one, player) -> { throw new NoSuchMethodError("thrown on purpose by the test"); });
            that(ServerQuests.book(run.helper().getLevel().getServer(), null).isEmpty(), "an error of the other mod");
        } finally {
            ServerQuests.set(null);
        }
    }

    private static List<Finding> findings(GameTestHelper helper) {
        CodexServer server = TestList.server(helper);
        server.drops().finish();
        return DropCheck.run(helper.getLevel().getServer(), server.codex(), server.drops()).stream().filter(one -> one.kind() == Finding.Kind.NO_QUEST || one.kind() == Finding.Kind.MISSING_QUEST).toList();
    }

    private static void check(GameTestHelper helper) {
        ServerQuests.Source before = null;
        try {
            if (!ModList.get().isLoaded("ftbquests")) equal(findings(helper), List.of(), "without quests");
            ServerQuests.set((one, player) -> Optional.of(new Book()));
            equal(findings(helper), List.of(), "with an empty book");
            ServerQuests.set((one, player) -> Optional.of(new Book().with("a", EntityType.WITHER, "h").with("KNOWN", null, "")));
            List<Finding> all = findings(helper);
            List<String> without = all.stream().filter(one -> one.kind() == Finding.Kind.NO_QUEST).map(Finding::what).toList();
            that(without.contains("minecraft:ender_dragon") && without.contains("lexiscope_tests:filed"), "bosses without a quest: " + without);
            that(!without.contains("minecraft:wither"), "the wither has one, also if nobody can see it yet");
            that(!without.contains("lexiscope_tests:scanned") && !without.contains("lexiscope_tests:buried") && without.stream().noneMatch(one -> one.contains("zombie")), "a file names it, and mobs don't need one");
            equal(all.stream().filter(one -> one.kind() == Finding.Kind.MISSING_QUEST).map(one -> one.mob().orElseThrow() + " " + one.what() + " in " + one.where()).sorted().toList(), List.of(
                    "lexiscope_tests:buried GONE in lexiscope_tests:lexiscope/entries/buried.json", "minecraft:panda GONE_TOO in lexiscope:lexiscope/entries/minecraft/panda.json, lexiscope_tests:lexiscope/entries/panda.json"), "quests the book does not have");
        } finally {
            ServerQuests.set(before);
        }
    }

    // ------------------------------------------------------------ FTB Quests

    /** What every boss finds in the book of the pack. Needs its book in config/ftbquests, see Probe-Vorlage/Phase12. */
    private static void pack(GameTestHelper helper) {
        QuestBook book = ServerQuests.book(helper.getLevel().getServer(), null).orElse(null);
        if (book == null) {
            TestMod.LOG.info("[CMP] no quests in the book");
            return;
        }
        long start = System.nanoTime();
        int bosses = 0, kill = 0;
        List<String> none = new ArrayList<>();
        for (CodexMob mob : TestList.codex(helper).mobs().stream().filter(CodexMob::isBoss).filter(mob -> !mob.id().getNamespace().startsWith("lexi")).sorted(Comparator.comparingInt(CodexMob::tier)).toList()) {
            List<String> named = mob.files().map(EntryFiles.Merged::entry).flatMap(MobEntry::quests).orElse(List.of());
            List<Entry> quests = Quests.of(book, mob.type(), named);
            if (quests.isEmpty()) none.add(mob.id().toString());
            else if (named.isEmpty()) kill++;
            TestMod.LOG.info("[CMP] QUEST tier {} {} {} {}", mob.tier(), mob.id(), quests.isEmpty() ? "NONE" : named.isEmpty() ? "kill" : "file", ids(quests));
            bosses++;
        }
        TestMod.LOG.info("[CMP] QUESTS {} bosses, {} by kill, without {}, {} ms", bosses, kill, none, (System.nanoTime() - start) / 1_000_000);
        equal(ids(Quests.of(book, EntityType.ZOMBIE, List.of())), "", "the placeholder of tasks with a tag");
    }
}
