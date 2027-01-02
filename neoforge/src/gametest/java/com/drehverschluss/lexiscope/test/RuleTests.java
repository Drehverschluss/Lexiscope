package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.data.RuleFiles.PowerLevel;
import com.drehverschluss.lexiscope.data.RuleFiles.Stage;
import com.drehverschluss.lexiscope.drops.DropBook;
import com.drehverschluss.lexiscope.drops.DropCheck;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.Finding;
import com.drehverschluss.lexiscope.places.Here;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;

/** Rules whose items depend on the level of the mob and the World Tier, and the Power Level. */
final class RuleTests {
    private static final String RULES = """
            {
              "world_tier_factor": [1, 2],
              "power_level": {
                "by_level": {"1": 1, "20": 2, "40": 4},
                "at_least": ["world_tier", "zone"],
                "bosses": {"by_tier": {"2": 3, "3": {"min": 4, "max": 5}}, "at_least": [{"of": "world_tier", "plus": 1}]}
              },
              "rows": [
                {"id": "table", "name": "table", "chance": {"normal": 0.5}, "table": "lexiscope_tests:rows/stage_%s", "stage": {"by_level": {"1": 1, "20": 2, "40": 3}, "by_world_tier": [1, 1, 2], "one_lower": 0.25}},
                {"id": "kinds", "name": "kinds", "chance": {"normal": 0.1}, "stage": {"by_level": {"1": 1, "20": 2}},
                 "kinds": [{"tag": "lexiscope_tests:stage_%s", "weight": 3}, {"tag": "lexiscope_tests:stones", "weight": 1}]},
                {"id": "without", "name": "without", "chance": {"normal": 0.3}, "pools": [{"tag": "lexiscope_tests:stones"}], "without": ["minecraft:granite"]},
                {"id": "item", "name": "item", "chance": {"normal": 0.6}, "pick": "item", "pools": [{"tag": "lexiscope_tests:stones"}, {"tag": "lexiscope_tests:stage_1", "from_level": 30, "or_world_tier": 2}]},
                {"id": "chest", "name": "chest", "chance": {"normal": 0.2}, "table": "lexiscope_tests:rows/gems", "one_of_chest": true},
                {"id": "boss", "name": "boss", "chance": {"boss": 0.25, "miniboss": 0.125}, "table": "lexiscope_tests:rows/gems"}
              ]
            }""";

    private RuleTests() {}

    static void register() {
        TestList.add("rules_stages", helper -> stages());
        TestList.add("rules_power_level", helper -> powerLevel());
        TestList.add("rules_with_stages_and_kinds", RuleTests::rows);
        TestList.add("rules_check", RuleTests::check);
    }

    private static RuleFiles.Loaded read(String json) {
        return RuleFiles.read(Map.of(TestList.id("lexiscope/drop_rules/one.json"), json), List.of());
    }

    private static void stages() {
        Stage stage = read(RULES).files().getFirst().content().rows().getFirst().stage().orElseThrow();
        equal(stage.of(5, 0, 9), Map.of(1, 1.0), "nothing lower than one");
        equal(stage.of(25, 0, 9), Map.of(2, 0.75, 1, 0.25), "sometimes one lower");
        equal(stage.of(5, 2, 9), Map.of(2, 1.0), "never lower than the World Tier wants");
        equal(stage.of(99, 2, 9), Map.of(3, 0.75, 2, 0.25), "the level is better than the World Tier");
        equal(stage.of(99, 7, 9), Map.of(3, 0.75, 2, 0.25), "the last number counts for higher World Tiers");
        equal(stage.of(99, 0, 2), Map.of(2, 1.0), "there is nothing better of this kind, so nothing lower either");
    }

    private static void powerLevel() {
        PowerLevel rule = read(RULES).files().getFirst().content().powerLevel().orElseThrow();
        equal(rule.ofMob(new Range(1, 45), 0, 0), new Range(1, 4), "by level");
        equal(rule.ofMob(new Range(1, 45), 2, 0), new Range(2, 4), "at least the World Tier");
        equal(rule.ofMob(new Range(1, 5), 2, 6), Range.of(6), "at least the zone");
        equal(rule.ofBoss(2, 0, 9), Optional.of(Range.of(3)), "the zone does not matter for bosses");
        equal(rule.ofBoss(3, 0, 0), Optional.of(new Range(4, 5)), "a range");
        equal(rule.ofBoss(3, 4, 0), Optional.of(Range.of(5)), "World Tier and one more");
        equal(rule.ofBoss(6, 1, 0), Optional.empty(), "no number for this tier");
    }

    private static Here here(GameTestHelper helper, Range levels, int worldTier) {
        return new Here(helper.getLevel(), helper.absolutePos(BlockPos.ZERO), Optional.empty(), Optional.of(levels), Optional.of(worldTier), 0, true);
    }

    private static String row(Drops drops, String name) {
        Drops.Row row = drops.rows().stream().filter(one -> one.look().name().equals(name)).findFirst().orElseThrow();
        return number(row.chance()) + " " + row.items().stream().map(item -> BuiltInRegistries.ITEM.getKey(item.item().getItem()).getPath() + " " + number(item.chance())).sorted().collect(Collectors.joining(", "));
    }

    private static String number(Optional<Double> chance) {
        return chance.map(p -> String.format(java.util.Locale.ROOT, "%.4f", p)).orElse("?");
    }

    private static void rows(GameTestHelper helper) {
        RuleFiles.Loaded rules = read(RULES);
        equal(rules.broken(), List.of(), "everything can be read");
        CodexMob zombie = TestList.codex(helper).get(TestList.id("minecraft:zombie")).orElseThrow(), wither = TestList.codex(helper).get(TestList.id("minecraft:wither")).orElseThrow(), cow = TestList.codex(helper).get(TestList.id("minecraft:cow")).orElseThrow();
        // A book of its own, the one of the server keeps its numbers.
        try (AutoCloseable now = RuleFiles.during(rules)) {
            DropBook book = new DropBook(helper.getLevel().getServer(), TestList.codex(helper));
            book.finish();
            Drops low = book.of(zombie, here(helper, Range.of(5), 0)).orElseThrow(), high = book.of(zombie, here(helper, Range.of(25), 0)).orElseThrow(), several = book.of(zombie, here(helper, new Range(18, 22), 0)).orElseThrow(), ascent = book.of(zombie, here(helper, Range.of(5), 2)).orElseThrow();
            equal(row(low, "without"), "0.3000 andesite 0.1500, diorite 0.1500", "one item is left out");
            equal(row(low, "kinds"), "0.1000 andesite 0.0083, apple 0.0750, diorite 0.0083, granite 0.0083", "three quarters for the first kind");
            equal(row(high, "kinds"), "0.1000 andesite 0.0083, bread 0.0375, carrot 0.0375, diorite 0.0083, granite 0.0083", "the same one stage better");
            equal(row(several, "kinds"), "0.1000 andesite ?, apple ?, bread ?, carrot ?, diorite ?, granite ?", "with several levels only the whole row has a number");
            equal(row(low, "item"), "0.6000 andesite 0.2000, diorite 0.2000, granite 0.2000", "the second pool is still closed");
            equal(row(ascent, "item"), "0.6000 andesite 0.1500, apple 0.1500, diorite 0.1500, granite 0.1500", "open from this World Tier on, and every item is equally likely");
            equal(row(low, "chest").substring(0, 7), "0.2000 ", "one item of a chest that is never empty");
            that(low.rows().stream().filter(one -> one.look().name().equals("chest")).allMatch(one -> one.items().stream().allMatch(item -> item.chance().isEmpty())), "nobody knows which item of the chest");
            equal(row(low, "table"), "0.5000 book 0.5000", "a table of this stage");
            equal(row(high, "table"), "0.5000 book 0.1250, clock 0.3750", "one stage better, or a quarter of the time still this one");
            equal(row(book.of(wither, null).orElseThrow(), "boss").substring(0, 6), "0.2500", "a boss");
            equal(book.of(cow, null).orElseThrow().rows(), List.of(), "nothing for animals");
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void check(GameTestHelper helper) {
        RuleFiles.Loaded rules = read("""
                {"accepted": ["too_many_rows"], "rows": [
                  {"id": "a", "name": "a", "chance": {"normal": 0.5}, "table": "lexiscope_tests:rows/many_%s", "stage": {"by_level": {"1": 1, "20": 3}, "by_world_tier": [2, 99]}},
                  {"id": "b", "name": "b", "chance": {"normal": 0.5}, "kinds": [{"tag": "lexiscope_tests:stage_%s", "max": 2}], "stage": {"by_level": {"1": 1, "20": 2, "30": 3}}},
                  {"id": "c", "name": "c", "chance": {"normal": 0.5}, "kinds": [{"tag": "lexiscope_tests:stage_%s"}], "stage": {"by_level": {"1": 1}, "by_world_tier": [1, 4]}},
                  {"id": "d", "name": "d", "chance": {"normal": 0.5}, "table": "lexiscope_tests:rows/many_%s"}
                ]}""");
        equal(rules.broken().size(), 1, "a stage is missing: " + rules.broken());
        try (AutoCloseable now = RuleFiles.during(rules)) {
            DropBook book = new DropBook(helper.getLevel().getServer(), TestList.codex(helper));
            book.finish();
            List<Finding> all = DropCheck.run(helper.getLevel().getServer(), TestList.codex(helper), book);
            CodexMob scripted = TestList.mob(TestList.codex(helper), "five_d");
            that(DropBook.onlyOwnLoot(scripted) && !DropBook.isOutOfReach(scripted), "a script reaches it");
            equal(all.stream().filter(one -> one.mob().equals(Optional.of(scripted.id())) && one.kind() == Finding.Kind.TOO_MANY_ROWS).map(Finding::accepted).toList(), List.of(true), "it has the rows of drop_sources, and the rules accept so many for everybody");
            List<String> found = all.stream().filter(one -> (one.where() + one.what()).contains("drop_rules/one")).map(one -> one.kind().code() + " " + one.what()).sorted().toList();
            equal(found, List.of("broken_file lexiscope_tests:lexiscope/drop_rules/one.json", "missing_table lexiscope_tests:rows/many_99", "missing_tag #lexiscope_tests:stage_4"), "every stage that can come is looked at, but none that a kind does not have");
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the check says about the files of the pack. Only to read. */
    static void checkOfPack(GameTestHelper helper) {
        List<Finding> all = DropCheck.run(helper.getLevel().getServer(), TestList.codex(helper), LootTests.book(helper));
        all.stream().filter(one -> !one.what().contains(TestMod.ID) && !one.where().contains(TestMod.ID)).forEach(one -> TestMod.LOG.info("[CMP] CHECK {} {} {} > {} in {}{}", one.mob().map(Object::toString).orElse("-"), one.kind().code(), one.what(), one.hint(), one.where(), one.accepted() ? " accepted" : ""));
    }
}
