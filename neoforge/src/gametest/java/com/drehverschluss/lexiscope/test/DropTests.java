package com.drehverschluss.lexiscope.test;

import com.drehverschluss.lexiscope.client.DropGroups;
import com.drehverschluss.lexiscope.client.ItemNames;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.codex.Variants;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.DropBook;
import com.drehverschluss.lexiscope.drops.DropCheck;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.Finding;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.drops.Problem;
import com.drehverschluss.lexiscope.drops.TableEntry;
import com.drehverschluss.lexiscope.network.DropItems;
import com.drehverschluss.lexiscope.network.DropsRequest;
import com.drehverschluss.lexiscope.network.DropsRequest.What;
import com.drehverschluss.lexiscope.network.LootView;
import com.drehverschluss.lexiscope.network.MobDrops;
import com.drehverschluss.lexiscope.network.TableRequest;
import com.drehverschluss.lexiscope.network.TableView;
import com.drehverschluss.lexiscope.server.CodexServer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

/** What mobs drop: the numbers against real rolls of the game, rows, uniqueness, and who may see loot tables. */
final class DropTests {
    private static final int KILLS = 20_000;

    private DropTests() {}

    static void register() {
        TestList.add("drops_like_real_kills_of_all_mobs", DropTests::likeRealKills);
        TestList.add("drops_of_the_vanilla_bosses", DropTests::vanillaBosses);
        TestList.add("drops_without_a_number", DropTests::unknown);
        TestList.add("drops_rows_and_sources", DropTests::rows);
        TestList.add("drops_only_here_and_what_is_made_of_it", DropTests::only);
        TestList.add("drops_loot_modifier", DropTests::modifier);
        TestList.add("drops_one_of_several_with_the_same_name", DropTests::groups);
        TestList.add("drops_files_broken_ones_only_lose_themselves", helper -> files());
        TestList.add("drops_tables_and_problems", DropTests::tables);
        TestList.add("drops_check_finds_every_mistake", DropTests::check);
        TestList.add("drops_check_command", DropTests::checkCommand);
        TestList.add("drops_names_of_items_with_the_same_name", DropTests::names);
        TestList.add("drops_tables_only_for_operators", DropTests::rights);
        TestList.add("drops_packets_survive_the_wire", DropTests::wire);
        TestList.add("drops_never_stop_the_server", DropTests::inSteps);
    }

    private static DropBook book(GameTestHelper helper) {
        DropBook book = TestList.server(helper).drops();
        book.finish();
        return book;
    }

    private static Drops drops(GameTestHelper helper, String mob) {
        return book(helper).of(TestList.mob(TestList.codex(helper), mob)).orElseThrow();
    }

    private static Drops.Line line(Drops drops, Item item) {
        return drops.lines().stream().filter(line -> line.item().is(item)).findFirst().orElseThrow(() -> new IllegalStateException("no " + item + " in " + drops.lines()));
    }

    private static void near(Optional<Double> is, double should, String what) {
        that(is.isPresent() && Math.abs(is.get() - should) < 1e-6, what + ": is " + is + ", should be " + should);
    }

    /** Every mob with a number is killed very often, and the chance and the amounts have to fit. Always the same random numbers, so it never fails by chance. */
    private static void likeRealKills(GameTestHelper helper) {
        RealKills kills = new RealKills();
        for (CodexMob entry : TestList.codex(helper).mobs()) kills.compare(entry, book(helper).of(entry).orElseThrow(), helper.getLevel(), helper.getLevel().getSharedSpawnPos());
        kills.done(135);
    }

    /** Rolls the loot tables of mobs for real and compares them with what was calculated. */
    static final class RealKills {
        private final RandomSource random = RandomSource.create(20270101);
        private final List<String> wrong = new ArrayList<>();
        private int lines;
        private double worst;

        void done(int least) {
            TestMod.LOG.info("Drops: {} lines with a number, {} kills each, farthest off {} standard deviations", lines, KILLS, String.format(Locale.ROOT, "%.1f", worst));
            that(wrong.isEmpty(), String.join("\n", wrong));
            that(lines >= least, "only " + lines + " lines compared");
        }

        void compare(CodexMob entry, Drops drops, ServerLevel level, BlockPos place) {
            if (drops.uses().stream().allMatch(use -> use.origin() != LootOrigin.OWN && use.origin() != LootOrigin.MODIFIER)) return;
            for (Variants body : Variants.of(entry.type(), level)) compare(entry, drops, level, place, body);
        }

        private void compare(CodexMob entry, Drops drops, ServerLevel level, BlockPos place, Variants body) {
            Mob mob = body.mob();
            mob.moveTo(place, 0, 0);
            ServerPlayer player = FakePlayerFactory.getMinecraft(level);
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob).withParameter(LootContextParams.ORIGIN, mob.position()).withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(player))
                    .withParameter(LootContextParams.ATTACKING_ENTITY, player).withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, player).withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player).create(LootContextParamSets.ENTITY);
            LootTable table = level.getServer().reloadableRegistries().getLootTable(mob.getLootTable());
            Codex.discard(mob);
            Map<String, int[]> seen = new HashMap<>(); // kills with it, smallest, largest, sum, sum of squares
            for (int i = 0; i < KILLS; i++) {
                Map<String, Integer> one = new HashMap<>();
                table.getRandomItems(params, random).stream().filter(stack -> !stack.isEmpty()).forEach(stack -> one.merge(key(stack), stack.getCount(), Integer::sum));
                one.forEach((key, count) -> {
                    int[] all = seen.computeIfAbsent(key, name -> new int[] {0, Integer.MAX_VALUE, 0, 0, 0});
                    all[0]++;
                    all[1] = Math.min(all[1], count);
                    all[2] = Math.max(all[2], count);
                    all[3] += count;
                    all[4] += count * count;
                });
            }
            for (Drops.Line line : drops.lines()) {
                LootOrigin origin = drops.uses().get(line.use()).origin();
                if (origin != LootOrigin.OWN && origin != LootOrigin.MODIFIER) continue; // not in the table that is rolled here
                int[] real = Optional.ofNullable(seen.remove(key(line.item()))).orElse(new int[5]);
                boolean isOther = !line.variants().isEmpty() && !line.variants().contains(body.label());
                if ((line.why().isPresent() || isOther) && real[0] > 0) wrong.add(entry.id() + " " + body.label() + " drops " + key(line.item()) + " although it should not: " + line);
                if (line.chance().isEmpty() || isOther) continue;
                lines++;
                double p = line.chance().get(), often = (double) real[0] / KILLS, off = Math.abs(often - p) / Math.max(1e-9, Math.sqrt(Math.max(p * (1 - p), 1e-7) / KILLS));
                worst = Math.max(worst, off);
                String what = entry.id() + " " + body.label() + " " + key(line.item()) + String.format(Locale.ROOT, ": calculated %.3f%% x %s, rolled %.3f%% x %d-%d", p * 100, line.amount(), often * 100, real[1], real[2]);
                if (off > 4.5) wrong.add(what);
                if (real[0] > 0 && (real[1] < line.amount().min() || real[2] > line.amount().max())) wrong.add(what + " (amount)");
                double mean = (double) real[3] / KILLS, spread = Math.sqrt(Math.max((double) real[4] / KILLS - mean * mean, 1e-7) / KILLS);
                if (Math.abs(mean - line.average()) > 4.5 * spread + 1e-9) wrong.add(what + String.format(Locale.ROOT, " (average %.4f, rolled %.4f)", line.average(), mean));
            }
            seen.forEach((key, real) -> wrong.add(entry.id() + " drops " + key + " " + real[0] + " times, nobody knows about it"));
        }
    }

    private static String key(ItemStack stack) {
        return stack.getItem() + (stack.getComponentsPatch().isEmpty() ? "" : " " + stack.getComponentsPatch());
    }

    private static void vanillaBosses(GameTestHelper helper) {
        for (String mob : List.of("wither", "ender_dragon", "warden", "elder_guardian")) {
            Drops drops = drops(helper, "minecraft:" + mob);
            drops.lines().forEach(line -> TestMod.LOG.info("DROPTABLE {} | {} | {} | {} | only {} | makes {} {} | trims {} | {}", mob, line.item().getHoverName().getString(),
                    line.chance().map(p -> String.format(Locale.ROOT, "%.3f%%", p * 100)).orElse("-"), line.amount(), line.only(), line.made().items().size(), line.made().items(), line.made().trims(), line.note()));
            equal(drops.rows(), List.of(), mob + " has no rows");
        }
        Drops wither = drops(helper, "minecraft:wither"), dragon = drops(helper, "minecraft:ender_dragon");
        near(line(wither, Items.NETHER_STAR).chance(), 1, "nether star");
        that(line(wither, Items.NETHER_STAR).only(), "the nether star is only from the wither");
        equal(line(wither, Items.NETHER_STAR).made().items().stream().map(ItemStack::getItem).toList(), List.of(Items.BEACON), "made of a nether star");
        equal(line(dragon, Items.DRAGON_EGG).note(), "lexiscope.drop.first_dragon", "note of the dragon egg");
        that(line(dragon, Items.DRAGON_EGG).only(), "a block that drops itself is no second place");
        that(!line(drops(helper, "minecraft:warden"), Items.SCULK_CATALYST).only(), "sculk catalysts are also in chests of the ancient city");
        Drops guardian = drops(helper, "minecraft:elder_guardian");
        that(line(guardian, Items.WET_SPONGE).only() && line(guardian, Items.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE).only() && line(guardian, Items.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE).made().trims(), "sponge and trim are only from the elder guardian");
        equal(guardian.lines().stream().filter(Drops.Line::only).count(), 2L, "only from the elder guardian");
        near(line(guardian, Items.PRISMARINE_SHARD).chance(), 2 / 3.0, "0 to 2 shards");
        equal(line(guardian, Items.PRISMARINE_SHARD).amount(), new Range(1, 2), "0 to 2 shards");
    }

    private static void unknown(GameTestHelper helper) {
        Drops drops = drops(helper, "only_mini");
        that(line(drops, Items.SPONGE).chance().isEmpty(), "the weather is another one every time");
        that(line(drops, Items.MUSIC_DISC_CAT).chance().isEmpty(), "only if a skeleton does it");
        near(line(drops, Items.APPLE).chance(), 1, "nothing else in the pool can come in a usual kill");
        Drops.Line cream = line(drops(helper, "minecraft:magma_cube"), Items.MAGMA_CREAM);
        near(cream.chance(), 0.25, "the same from all that have it");
        equal(cream.variants(), List.of("lexiscope.size.medium", "lexiscope.size.large"), "not from small ones");
    }

    private static void rows(GameTestHelper helper) {
        Drops boss = drops(helper, "filed"), mini = drops(helper, "tagged");
        equal(boss.rows().stream().map(row -> row.look().name()).toList(), List.of("Books", "Gems", "Gone"), "rows in their order, only those the boss has");
        Drops.Row books = boss.rows().get(0), gems = boss.rows().get(1), gone = boss.rows().get(2);
        near(books.chance(), 1, "books");
        equal(books.amount(), Range.of(4), "two rolls with two books each");
        near(gems.chance(), 0.05, "gems");
        equal(gems.items().size(), 4, "items of a row");
        near(gems.items().get(0).chance(), 0.0125, "one of four gems");
        that(gone.chance().isEmpty() && gone.items().isEmpty(), "a row whose table is missing");
        equal(boss.lines(), List.of(), "items of rows are not listed again");
        equal(mini.rows().stream().map(row -> row.look().name()).toList(), List.of("Gems"), "a miniboss has its own table");
        near(mini.rows().getFirst().chance(), 0.5, "gems of a miniboss");
        equal(drops(helper, "minecraft:cow").rows(), List.of(), "no rows for others");
        DropItems items = DropItems.of(1, 1, gems).getFirst();
        equal(items.filters(), List.of("Blue", "Trims"), "filters");
        equal(items.items().stream().map(DropItems.Entry::filters).toList(), List.of(3, 2, 2, 2), "which filters fit");
    }

    private static void only(GameTestHelper helper) {
        Drops drops = drops(helper, "tagged");
        Drops.Line slab = line(drops, Items.PETRIFIED_OAK_SLAB);
        that(slab.only(), "can be made, but only of its own parts");
        equal(slab.made().items().stream().map(ItemStack::getItem).toList(), List.of(Items.COMMAND_BLOCK_MINECART, Items.STRUCTURE_VOID), "made of it and of its parts");
        equal(slab.made().gives().stream().map(ItemStack::getItem).toList(), List.of(Items.KNOWLEDGE_BOOK), "its parts");
        that(!line(drops, Items.NETHERITE_BLOCK).only(), "can be made of other things");
        that(!line(drops, Items.HEAVY_CORE).only(), "is in a chest as well");
    }

    private static void modifier(GameTestHelper helper) {
        Drops drops = drops(helper, "tagged");
        Drops.Line shard = line(drops, Items.ECHO_SHARD);
        near(shard.chance(), 0.25, "half of the kills, and then half of the rolls");
        Drops.Use use = drops.uses().get(shard.use());
        equal(use.origin(), LootOrigin.MODIFIER, "origin");
        equal(use.from(), "lexiscope_tests:loot_modifiers/added.json", "file of the modifier");
        that(drops(helper, "plain").lines().stream().noneMatch(line -> line.item().is(Items.ECHO_SHARD)), "only for the table it names");
    }

    /** The names of the items that share a line, lines with a single item are left out. */
    private static List<List<String>> groups(Drops drops) {
        List<MobDrops.Line> lines = MobDrops.of(0, false, drops, Sight.ALL, Optional.empty(), Optional.empty()).getFirst().lines();
        return DropGroups.of(lines, IntStream.range(0, lines.size()).boxed().toList()).stream().filter(group -> group.size() > 1)
                .map(group -> group.stream().map(i -> BuiltInRegistries.ITEM.getKey(lines.get(i).item().getItem()).getPath().replace("music_disc_", "")).sorted().toList()).sorted(Comparator.comparing(Object::toString)).toList();
    }

    private static void groups(GameTestHelper helper) {
        List<List<String>> creeper = groups(drops(helper, "minecraft:creeper"));
        equal(creeper.size(), 1, "the records of a creeper are one line " + creeper);
        equal(creeper.getFirst().size(), 12, "with all of them " + creeper);
        // Not in there: another weight, a pool that is rolled twice, pools of their own, a record that also comes from elsewhere, and the paper with its own name
        equal(groups(drops(helper, "picks")), List.of(List.of("11", "otherside"), List.of("13", "cat"), List.of("mellohi", "strad")), "only what really comes one at a time with the same chance");
        List<String> others = new ArrayList<>();
        for (CodexMob mob : TestList.codex(helper).mobs()) if (!mob.id().getNamespace().equals(TestMod.ID) && !mob.id().getPath().equals("creeper") && !groups(book(helper).of(mob).orElseThrow()).isEmpty()) others.add(mob.id() + " " + groups(book(helper).of(mob).orElseThrow()));
        TestMod.LOG.info("Drops: other mobs with lines for several items: {}", others);
    }

    private static void files() {
        Map<ResourceLocation, String> rows = new HashMap<>();
        List<String> broken = List.of("", "{", "[]", "{}", "{\"name\":\"a\"}", "{\"name\":\"a\",\"table\":\"Not An Id\"}", "{\"name\":\"a\",\"table\":\"a:b\",\"filters\":[{\"name\":\"x\"}]}");
        for (int i = 0; i < broken.size(); i++) rows.put(TestList.id("broken_" + i), broken.get(i));
        rows.put(TestList.id("b"), "{\"name\":\"b\",\"table\":\"a:b\"}");
        rows.put(TestList.id("a"), "{\"name\":\"a\",\"table\":\"a:a\",\"order\":5}");
        DropFiles.Loaded read = DropFiles.read(rows, Map.of(TestList.id("one"), "{\"entities\":\"minecraft:cow\",\"table\":\"a:b\"}"), List.of());
        equal(read.rows().stream().map(row -> row.content().look().name()).toList(), List.of("b", "a"), "rows by their order");
        equal(read.broken().size(), broken.size(), "broken files " + read.broken());
        equal(read.sources().size(), 1, "sources");
        equal(DropFiles.current().broken().stream().map(one -> one.file().getPath()).toList(), List.of("lexiscope/drop_rows/broken.json"), "broken file of the test mod");
    }

    private static void tables(GameTestHelper helper) {
        DropBook book = book(helper);
        CodexMob filed = TestList.mob(TestList.codex(helper), "filed"), wither = TestList.mob(TestList.codex(helper), "minecraft:wither");
        List<TableEntry> gems = book.entries(TestList.id("rows/gems"), filed, null);
        equal(gems.size(), 4, "entries");
        near(gems.getFirst().chance(), 0.25, "a fourth");
        equal(gems.getFirst().id(), "minecraft:diamond", "id");
        equal(book.entries(TestList.id("rows/tier"), filed, null).stream().map(TableEntry::kind).distinct().toList(), List.of(TableEntry.Kind.TABLE), "tables in a table");
        equal(book.problems(TestList.id("rows/gems"), filed), List.of(), "nothing wrong");
        equal(book.problems(TestList.id("rows/tier"), filed), List.of(new Problem(Problem.Kind.MISSING_TABLE, "lexiscope_tests:rows/gone", "")), "a missing table in it");
        equal(book.problems(TestList.id("entities/other/two"), filed).getFirst().better(), "lexiscope_tests:rows/two", "the table that was probably meant");
        equal(book.problems(TestList.id("entities/filed"), filed).getFirst().kind(), Problem.Kind.MISSING_TABLE, "a boss without a table");
        equal(book.problems(TestList.id("minecraft:entities/wither"), wither), List.of(), "empty, but the star comes without a table");
    }

    private static List<Finding> findings(GameTestHelper helper) {
        return DropCheck.run(helper.getLevel().getServer(), TestList.codex(helper), book(helper));
    }

    private static void check(GameTestHelper helper) {
        List<Finding> all = findings(helper);
        List<String> found = all.stream().filter(one -> !one.accepted()).map(one -> one.mob().map(ResourceLocation::getPath).orElse("-") + " " + one.kind().code() + " " + one.what().replace("lexiscope_tests:", "") + (one.hint().isEmpty() || one.kind() == Finding.Kind.BROKEN_FILE ? "" : " > " + one.hint().replace("lexiscope_tests:", ""))).sorted().toList();
        List<String> should = List.of(
                "- broken_file lexiscope/drop_rows/broken.json", "- broken_file lexiscope/drop_rules/mobs.json", "- broken_file lexiscope/groups/broken.json", "- broken_file lexiscope/steps/broken_bosses.json", "- missing_table rows/never", "scanned no_own_table entities/scanned", "buried no_own_table entities/buried", "endling no_own_table entities/endling",
                "filed missing_table rows/gone", "filed no_own_table entities/filed",
                "five_d no_own_table entities/five_d", "five_d too_many_rows 8 > 7", "five_e no_own_table entities/five_e",
                "only_mini broken_table broken/item > minecraft:dimond", "only_mini empty_table broken/empty", "only_mini empty_tag #nothing", "only_mini missing_item minecraft:no_such_thing", "only_mini missing_tag #gone",
                "six_a possible_boss six_a > 900", "tagged tier_conflict 5 > 3");
        for (String one : should) that(found.contains(one), "not found: " + one + "\nfound: " + String.join("\n", found));
        equal(found.size(), should.size() + 1, "nothing else is wrong, and two rows of the rules are: " + String.join("\n", found));
        equal(all.stream().filter(Finding::accepted).map(Finding::what).toList(), List.of("lexiscope_tests:broken/wanted", "lexiscope_tests:entities/taged"), "one is meant to be empty, the other is in the jar of a mod, where no pack can change it");
        that(all.stream().noneMatch(one -> one.mob().filter(mob -> mob.getNamespace().equals("minecraft")).isPresent()), "nothing wrong with the mobs of the game");
    }

    private static void checkCommand(GameTestHelper helper) {
        book(helper);
        MinecraftServer server = helper.getLevel().getServer();
        List<String> said = new ArrayList<>();
        CommandSource listener = new CommandSource() {
            @Override
            public void sendSystemMessage(Component text) {
                said.add(text.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(listener), "lexiscope check");
        that(said.size() > 8 && said.size() < 16 && said.getLast().contains("lexiscope/check.txt"), "only a summary: " + said);
        int before = said.size();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(listener).withPermission(0), "lexiscope check");
        that(said.subList(before, said.size()).stream().noneMatch(text -> text.contains("check.txt")), "not without rights");
        try {
            String file = Files.readString(server.getServerDirectory().resolve("lexiscope/check.txt"));
            for (String part : List.of("lexiscope_tests:only_mini", "minecraft:dimond", "Accepted in the file of the mob", "lexiscope_tests:rows/gone")) that(file.contains(part), part + " is missing in\n" + file);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void names(GameTestHelper helper) {
        Item.TooltipContext context = Item.TooltipContext.of(helper.getLevel());
        for (var one : Map.of(Items.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE, "Tide Armor Trim", Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, "Netherite Upgrade", Items.MUSIC_DISC_CAT, "C418 - cat", Items.FLOWER_BANNER_PATTERN, "Flower Charge",
                Items.NETHER_STAR, "Nether Star", Items.DIAMOND_SWORD, "Diamond Sword", Items.POTION, "Uncraftable Potion").entrySet()) equal(ItemNames.of(new ItemStack(one.getKey()), context), one.getValue(), one.getKey().toString());
        ItemStack named = new ItemStack(Items.MUSIC_DISC_CAT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        equal(ItemNames.of(named, context), "Mine", "a name of its own");
        Map<String, List<String>> same = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) same.computeIfAbsent(ItemNames.of(new ItemStack(item), context), key -> new ArrayList<>()).add(item.toString());
        same.values().removeIf(items -> items.size() < 2);
        TestMod.LOG.info("Items of the game that still share a name: {}", same);
        that(same.size() <= 3, "items that can't be told apart: " + same);
    }

    /** Also somebody who sends the request by hand gets nothing. */
    private static void rights(GameTestHelper helper) {
        book(helper);
        CodexServer server = TestList.server(helper);
        int mob = BuiltInRegistries.ENTITY_TYPE.getId(TestList.mob(TestList.codex(helper), "filed").type());
        try (Bot bot = new Bot(helper.getLevel(), "NoOperator", Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)))) {
            DropsRequest tables = new DropsRequest(mob, What.TABLES.ordinal(), 0, false);
            TableRequest table = new TableRequest(mob, "lexiscope_tests:rows/gems");
            that(server.answer(bot.player, tables).isEmpty() && server.answer(bot.player, table).isEmpty(), "a normal player gets no loot tables");
            that(server.answer(bot.player, new DropsRequest(mob, 0, 0, false)).getFirst() instanceof MobDrops, "but the drops");
            that(server.answer(bot.player, new DropsRequest(mob, What.ROW.ordinal(), 1, false)).getFirst() instanceof DropItems, "and the items of a row");
            bot.player.setGameMode(GameType.CREATIVE);
            that(server.answer(bot.player, tables).getFirst() instanceof LootView && server.answer(bot.player, table).getFirst() instanceof TableView, "in creative mode also the tables");
            bot.player.setGameMode(GameType.SPECTATOR);
            that(server.answer(bot.player, tables).isEmpty(), "not as a spectator");
            bot.player.setGameMode(GameType.CREATIVE);
            for (DropsRequest wrong : List.of(new DropsRequest(-1, 0, 0, false), new DropsRequest(999_999, 0, 0, false), new DropsRequest(mob, 9, 0, false), new DropsRequest(mob, -1, 0, false), new DropsRequest(mob, What.ROW.ordinal(), 3, false),
                    new DropsRequest(mob, What.ROW.ordinal(), -1, false), new DropsRequest(mob, What.MADE.ordinal(), 0, false))) equal(server.answer(bot.player, wrong), List.of(), wrong.toString());
            equal(server.answer(bot.player, new TableRequest(mob, "Not An Id")), List.of(), "a wrong id");
            that(((TableView) server.answer(bot.player, new TableRequest(mob, "no:table")).getFirst()).problems().size() == 1, "a table that does not exist");
        }
    }

    private static void wire(GameTestHelper helper) {
        Drops drops = drops(helper, "filed");
        MobDrops packet = MobDrops.of(7, false, drops, Sight.ALL, Optional.empty(), Optional.empty()).getFirst();
        MobDrops back = sent(helper, MobDrops.STREAM_CODEC, packet);
        equal(back.rows().get(0).name() + back.rows().get(1).kinds(), "Books4", "rows");
        near(back.rows().get(1).chance(), (double) (float) 0.05, "chance");
        that(back.rows().get(2).chance().isEmpty(), "no chance");
        MobDrops star = sent(helper, MobDrops.STREAM_CODEC, MobDrops.of(7, false, drops(helper, "minecraft:wither"), Sight.ALL, Optional.empty(), Optional.empty()).getFirst());
        that(star.lines().getFirst().item().is(Items.NETHER_STAR) && star.lines().getFirst().only() && star.lines().getFirst().makes() == 1, "line");
        equal(sent(helper, DropItems.STREAM_CODEC, DropItems.of(7, 1, drops.rows().get(1)).getFirst()).filters(), List.of("Blue", "Trims"), "filters");
        LootView view = LootView.of(7, drops, table -> 2);
        equal(sent(helper, LootView.STREAM_CODEC, view), view, "view");
        TableView table = TableView.of(7, "a:b", book(helper).entries(TestList.id("rows/tier"), TestList.mob(TestList.codex(helper), "filed"), null), List.of(new Problem(Problem.Kind.EMPTY_TAG, "#a:b", ""))).getFirst();
        equal(sent(helper, TableView.STREAM_CODEC, table).problems(), table.problems(), "table");
        // a long list comes in parts
        Drops.Row row = drops.rows().get(1);
        Drops.Row many = new Drops.Row(row.look(), row.id(), row.table(), row.chance(), row.amount(), IntStream.range(0, 450).mapToObj(i -> row.items().getFirst()).toList(), 0, Optional.empty());
        equal(DropItems.of(7, 1, many).stream().map(one -> one.items().size()).toList(), List.of(200, 200, 50), "parts");
    }

    private static <T> T sent(GameTestHelper helper, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T packet) {
        return TestList.overTheWire(helper, codec, packet, 10_000);
    }

    private static void inSteps(GameTestHelper helper) {
        DropBook book = new DropBook(helper.getLevel().getServer(), TestList.codex(helper));
        that(!book.isReady() && book.of(TestList.mob(TestList.codex(helper), "filed")).isEmpty(), "nothing is known before the tables are read");
        int ticks = 0;
        long longest = 0, all = 0;
        while (!book.isReady()) {
            long start = System.nanoTime();
            book.work(2_000_000);
            long took = System.nanoTime() - start;
            longest = Math.max(longest, took);
            all += took;
            that(++ticks < 10_000, "never ready");
        }
        TestMod.LOG.info("Drops: ready after {} ticks, {} ms together, longest tick {} ms", ticks, all / 1_000_000, longest / 1_000_000.0);
    }
}
