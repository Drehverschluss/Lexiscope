package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;
import static com.drehverschluss.lexiscope.test.TestList.id;

import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.codex.Sight.Part;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.progress.Progress;
import com.drehverschluss.lexiscope.scan.Scanners;
import com.drehverschluss.lexiscope.server.CodexServer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** With the real Journeyscope and its items: gt.sh journeyscope. Takes some hundred ticks, because it looks around in its own time. */
final class JourneyscopeTests {
    private static final String SURFACE = "scanned", BURIED = "buried", NETHER = "five_e", END = "endling", LOOSE = "five_d";
    private static final String S1 = "name strength", S2 = S1 + " more_players fight", S3 = S2 + " own_drops common_rows rare_rows", S4 = S3 + " chances";
    /** Journeyscope looks at the hands every 5 ticks, at the chunks a few at a time, and Lexiscope asks once a second. */
    private static final int WAIT = 45;
    /** Chunks that stay loaded around every place. */
    private static final int AROUND = 3;

    private final GameTestHelper helper;
    private final CodexServer server;
    private final List<Runnable> steps = new ArrayList<>();
    private final List<Bot> bots = new ArrayList<>();
    private final List<Mob> mobs = new ArrayList<>();
    private final List<String> wrong = new ArrayList<>();
    private int checks;
    /** Chunks that were just loaded. Their mobs are read in real time, and the ticks of a test server are much faster than that. */
    private final Map<Long, ServerLevel> loading = new java.util.HashMap<>();

    private JourneyscopeTests(GameTestHelper helper) {
        this.helper = helper;
        server = TestList.server(helper);
    }

    static void register() {
        if (!ModList.get().isLoaded("journeyscope")) return;
        if (Boolean.getBoolean("lexiscope.no_scanners")) TestList.add("journeyscope_without_scanners", JourneyscopeTests::off);
        else {
            TestList.addLong("journeyscope_surface", 6000, helper -> new JourneyscopeTests(helper).surface());
            TestList.addLong("journeyscope_below_and_far_away", 6000, helper -> new JourneyscopeTests(helper).elsewhere());
            TestList.addLong("journeyscope_meetings_and_mobs", 6000, helper -> new JourneyscopeTests(helper).meetings());
            TestList.addLong("journeyscope_speed", 6000, helper -> new JourneyscopeTests(helper).speed());
        }
    }

    /** An old version, or the scanners are turned off: nothing is hidden and nothing breaks. */
    private static void off(GameTestHelper helper) {
        CodexServer server = TestList.server(helper);
        Services.PLATFORM.setBossesByScanner(true);
        try (Bot bot = new Bot(helper.getLevel(), "LexiOff", helper.absolutePos(BlockPos.ZERO).getCenter())) {
            server.checkSettings();
            that(!Scanners.areActive(), "no scanners");
            that(server.list(bot.player).scanner().isEmpty() && server.list(bot.player).lines().stream().noneMatch(line -> line.isHidden()), "everything is open");
            server.answer(bot.player, new MobRequest(TestList.mob(server.codex(), SURFACE).key(), false)).ifPresentOrElse(details -> equal(details.finds().isPresent(), Scanners.isThere(), "a button only with a map"), () -> that(false, "no answer"));
        } finally {
            Services.PLATFORM.setBossesByScanner(false);
            server.checkSettings();
        }
    }

    // ------------------------------------------------------------ helpers

    private void run() {
        Services.PLATFORM.setBossesByScanner(true);
        Services.PLATFORM.setMobsByKills(true);
        server.checkSettings();
        that(Scanners.areActive(), "the scanners are on");
        next(steps.iterator());
    }

    private void next(Iterator<Runnable> left) {
        helper.runAfterDelay(WAIT, () -> {
            try {
                loading.entrySet().removeIf(one -> one.getValue().areEntitiesLoaded(one.getKey()) && one.getValue().isPositionEntityTicking(new ChunkPos(one.getKey()).getMiddleBlockPosition(0)));
                if (!loading.isEmpty()) {
                    next(left);
                    return;
                }
                // NeoForge reads the file again shortly after it was written. The test before this one has written it as well, and its values can come back.
                if (!Services.PLATFORM.mobsByKills()) Services.PLATFORM.setMobsByKills(true);
                if (!Services.PLATFORM.bossesByScanner()) Services.PLATFORM.setBossesByScanner(true);
                if (left.hasNext()) {
                    left.next().run();
                    next(left);
                    return;
                }
                TestMod.LOG.info("[CMP] {} checks with the real Journeyscope, {} wrong", checks, wrong.size());
                end();
                equal(wrong, List.of(), "what is unlocked");
                helper.succeed();
            } catch (RuntimeException | Error e) {
                TestMod.LOG.error("[FAIL] journeyscope", e);
                end();
                throw e;
            }
        });
    }

    private void end() {
        bots.forEach(Bot::close);
        mobs.forEach(Mob::discard);
        Services.PLATFORM.setBossesByScanner(false);
        Services.PLATFORM.setMobsByKills(false);
        server.checkSettings();
    }

    private Bot bot(String name) {
        Bot bot = new Bot(helper.getLevel(), name, helper.absolutePos(BlockPos.ZERO).getCenter().add(0, 3, 0));
        bot.player.getAbilities().flying = true;
        bots.add(bot);
        return bot;
    }

    private void step(Runnable step) {
        steps.add(step);
    }

    /** @param main and {@code off}: items of Journeyscope, null for an empty hand */
    private void hold(Bot bot, String main, String off) {
        step(() -> {
            bot.player.setItemInHand(InteractionHand.MAIN_HAND, item(main));
            bot.player.setItemInHand(InteractionHand.OFF_HAND, item(off));
        });
    }

    private static ItemStack item(String name) {
        return name == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id("journeyscope:" + name)).map(ItemStack::new).orElseThrow();
    }

    private void move(Bot bot, ServerLevel level, BlockPos to) {
        step(() -> bot.player.teleportTo(level, to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0, 0));
    }

    private void sees(Bot bot, String boss, String should, String when) {
        step(() -> {
            checks++;
            Sight sight = server.answer(bot.player, new MobRequest(TestList.mob(server.codex(), boss).key(), false)).map(MobDetails::sight).orElse(Sight.NOTHING);
            List<String> parts = new ArrayList<>();
            for (Part part : Part.values()) if (sight.has(part)) parts.add(part.name().toLowerCase(Locale.ROOT));
            String is = parts.isEmpty() ? "nothing" : String.join(" ", parts);
            if (!is.equals(should)) wrong.add(boss + ", " + when + ": " + is + " instead of " + should);
        });
    }

    private void load(ServerLevel level, ChunkPos chunk) {
        for (int x = -AROUND; x <= AROUND; x++) for (int z = -AROUND; z <= AROUND; z++) {
            level.setChunkForced(chunk.x + x, chunk.z + z, true);
            level.getChunk(chunk.x + x, chunk.z + z);
            // The ones at the edge never tick.
            if (Math.abs(x) < AROUND - 1 && Math.abs(z) < AROUND - 1) loading.put(ChunkPos.asLong(chunk.x + x, chunk.z + z), level);
        }
    }

    /** As if the world had been generated with it. Its parts are the ones of an outpost. @param y the lowest part @return the middle of its first part */
    private BlockPos plant(ServerLevel level, BlockPos at, String id) {
        ServerLevel over = helper.getLevel().getServer().overworld();
        ChunkPos chunk = new ChunkPos(at);
        load(level, chunk);
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        StructureStart parts = registry.get(id("minecraft:pillager_outpost")).generate(over.registryAccess(), over.getChunkSource().getGenerator(), over.getChunkSource().getGenerator().getBiomeSource(), over.getChunkSource().randomState(), over.getStructureManager(), 1, chunk, 0, over, biome -> true);
        var tower = parts.getPieces().getFirst();
        tower.move(0, at.getY() - tower.getBoundingBox().minY(), 0);
        StructureStart start = new StructureStart(registry.get(id(id)), chunk, 0, new PiecesContainer(List.of(tower)));
        level.getChunk(chunk.x, chunk.z).setStartForStructure(start.getStructure(), start);
        var box = tower.getBoundingBox();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) level.getChunk(x, z).addReferenceForStructure(start.getStructure(), chunk.toLong());
        return box.getCenter();
    }

    // ------------------------------------------------------------ tests

    private void surface() {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(0, 1, 0)).offset(600, 0, 600), tower = plant(level, at, "minecraft:pillager_outpost");
        Bot one = bot("LexiReal"), two = bot("LexiTwo"), winner = bot("LexiWinner");
        move(one, level, tower);
        sees(one, SURFACE, "nothing", "without a scanner");
        hold(one, "structure_scanner_1", null);
        sees(one, SURFACE, "name", "structure scanner 1");
        String[] should = {S1, S2, S3, S4}, scanners = {"danger_scanner_1", "danger_scanner_2", "danger_scanner_3", "grand_scanner"};
        for (int i = 0; i < 4; i++) {
            hold(one, "structure_scanner_1", scanners[i]);
            sees(one, SURFACE, should[i], scanners[i]);
        }
        hold(one, null, "danger_scanner_1");
        sees(one, SURFACE, S4, "a weaker one afterwards");
        sees(two, SURFACE, "nothing", "another player");
        // The other way round: the danger scanner comes first.
        hold(two, "danger_scanner_3", null);
        move(two, level, tower);
        sees(two, SURFACE, "nothing", "only danger scanner 3");
        hold(two, "danger_scanner_3", "structure_scanner_2");
        sees(two, SURFACE, S3, "then the structure scanner");
        step(() -> server.tracker().setKills(winner.id(), id(SURFACE), 1));
        sees(winner, SURFACE, S4, "a victory without any scanner");
        step(() -> {
            Progress again = Progress.load(Progress.of(level.getServer()).save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()));
            checks++;
            if (!again.ofBoss(two.id(), id(SURFACE), com.drehverschluss.lexiscope.codex.BossSteps.USUAL).has(Part.OWN_DROPS)) wrong.add("the file of the world has lost something");
            for (Bot bot : List.of(one, two, winner)) bot.player.getInventory().clearContent();
            for (String name : List.of("LexiReal", "LexiTwo", "LexiWinner")) level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack(), "journeyscope reset " + name);
        });
        sees(one, SURFACE, "nothing", "after /journeyscope reset");
        sees(two, SURFACE, "nothing", "after /journeyscope reset");
        sees(winner, SURFACE, S4, "a victory stays after /journeyscope reset");
        run();
    }

    private void elsewhere() {
        ServerLevel level = helper.getLevel(), nether = level.getServer().getLevel(Level.NETHER), end = level.getServer().getLevel(Level.END);
        // A roof of stone over the whole place, the city below it.
        BlockPos at = helper.absolutePos(new BlockPos(0, 1, 0)).offset(-600, 0, 600), city = plant(level, at, "minecraft:ancient_city"), above = new BlockPos(city.getX(), city.getY() + 40, city.getZ());
        for (BlockPos pos : BlockPos.betweenClosed(above.offset(-40, 0, -40), above.offset(40, 0, 40))) level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos bastion = plant(nether, new BlockPos(3200, 60, 3200), "minecraft:bastion_remnant"), tower = plant(end, new BlockPos(3200, 80, 3200), "minecraft:end_city");
        Bot one = bot("LexiDeep");
        hold(one, "structure_scanner_3", "danger_scanner_1");
        move(one, level, above.above(2));
        sees(one, BURIED, "name", "from above with danger scanner 1");
        hold(one, null, "danger_scanner_3");
        sees(one, BURIED, "name", "from above with danger scanner 3, the player has to go down");
        hold(one, null, "danger_scanner_2");
        move(one, level, city);
        sees(one, BURIED, "name", "below ground with danger scanner 2");
        hold(one, null, "danger_scanner_3");
        sees(one, BURIED, S3, "below ground with danger scanner 3, three steps at once");
        hold(one, "structure_scanner_1", "danger_scanner_2");
        move(one, nether, bastion);
        sees(one, NETHER, "name", "in the Nether with danger scanner 2");
        hold(one, "structure_scanner_1", "danger_scanner_3");
        sees(one, NETHER, S3, "in the Nether with danger scanner 3");
        hold(one, "structure_scanner_1", "danger_scanner_1");
        move(one, end, tower);
        sees(one, END, S1, "in the End with danger scanner 1");
        step(() -> {
            checks++;
            List<String> dimensions = new ArrayList<>();
            for (String boss : List.of(BURIED, NETHER, END, SURFACE, LOOSE)) dimensions.add(server.answer(one.player, new MobRequest(TestList.mob(server.codex(), boss).key(), true)).flatMap(MobDetails::finds).map(finds -> finds.stream().map(find -> find.dimension().getPath()).toList().toString()).orElse("-"));
            // The last two are hidden, so there is no answer at all.
            if (!dimensions.equals(List.of("[overworld]", "[the_nether]", "[the_end]", "-", "-"))) wrong.add("places on the map: " + dimensions);
            List<Boolean> deep = server.list(one.player).lines().stream().filter(line -> line.boss() && !line.isHidden() && line.clue().isPresent()).map(line -> line.clue().get().least() == 3).toList();
            if (!deep.equals(List.of(true, false, true)) && !deep.equals(List.of(true, true, false)) && !deep.equals(List.of(false, true, true))) wrong.add("where weak scanners do not work: " + deep);
        });
        run();
    }

    private void meetings() {
        ServerLevel level = helper.getLevel();
        // Not in the box of the test: it has a roof, so it counts as below ground.
        // All of it in one chunk: nobody sees farther on a test server, and a scanner never reaches farther than the view distance.
        BlockPos at = new ChunkPos(helper.absolutePos(BlockPos.ZERO).offset(600, 0, -600)).getMiddleBlockPosition(helper.absolutePos(new BlockPos(0, 2, 0)).getY());
        load(level, new ChunkPos(at));
        Vec3 place = at.getCenter();
        Bot one = bot("LexiMeets");
        step(() -> {
            for (EntityType<?> type : List.of(BuiltInRegistries.ENTITY_TYPE.get(id(LOOSE)), BuiltInRegistries.ENTITY_TYPE.get(id(SURFACE)), EntityType.ZOMBIE)) {
                Mob mob = (Mob) type.create(level);
                mob.moveTo(place.add(3, 0, mobs.size() * 2));
                mob.setNoAi(true);
                mob.setPersistenceRequired();
                if (type == EntityType.ZOMBIE) mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.STONE_BUTTON)); // no sunburn
                if (type == EntityType.ZOMBIE) mob.getPersistentData().putBoolean("lexi.boss", true);
                level.addFreshEntity(mob);
                mobs.add(mob);
            }
        });
        move(one, level, BlockPos.containing(place));
        sees(one, LOOSE, "nothing", "met without a scanner");
        hold(one, "structure_scanner_3", null);
        sees(one, LOOSE, "nothing", "a structure scanner does not help");
        hold(one, "danger_scanner_2", null);
        sees(one, LOOSE, S2, "a boss without a structure, met with danger scanner 2");
        sees(one, SURFACE, S2, "a boss that was summoned somewhere else");
        sees(one, BURIED, "nothing", "a boss that is not there");
        step(() -> {
            checks++;
            if (mobs.stream().anyMatch(Mob::isRemoved)) wrong.add("a mob of the test is gone: " + mobs.stream().map(Mob::getRemovalReason).toList());
            Progress progress = Progress.of(level.getServer());
            Map<String, Integer> known = new java.util.TreeMap<>();
            for (String mob : List.of("minecraft:zombie", "lexiscope_group/marked", "minecraft:husk")) known.put(mob, progress.known(one.id(), id(mob)) * 10 + progress.view(one.id(), id(mob)).kills());
            if (!known.equals(Map.of("minecraft:zombie", 10, "lexiscope_group/marked", 10, "minecraft:husk", 0))) wrong.add("normal mobs: " + known);
        });
        hold(one, null, "grand_scanner");
        sees(one, LOOSE, S4, "the Grand Scanner");
        step(() -> {
            mobs.forEach(Mob::discard);
            one.player.getInventory().clearContent();
        });
        sees(one, LOOSE, S4, "stays when the boss is gone");
        step(() -> level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack(), "journeyscope reset LexiMeets"));
        sees(one, LOOSE, "nothing", "after /journeyscope reset");
        run();
    }

    /** 200 mobs around a player with the Grand Scanner in the hand: what Lexiscope needs for it, by itself and with everything to unlock. */
    private void speed() {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(0, 2, 0)).offset(-600, 0, -600);
        load(level, new ChunkPos(at));
        Bot one = bot("LexiSpeed");
        hold(one, "grand_scanner", null);
        move(one, level, at);
        step(() -> {
            for (int i = 0; i < 200; i++) {
                Mob mob = (Mob) List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.COW, EntityType.SPIDER, BuiltInRegistries.ENTITY_TYPE.get(id(LOOSE))).get(i % 5).create(level);
                mob.moveTo(at.getX() + i % 20 - 10, at.getY(), at.getZ() + i / 20 - 5);
                mob.setNoAi(true);
                mob.setPersistenceRequired();
                level.addFreshEntity(mob);
                mobs.add(mob);
            }
            double first = time(one, 1), on = time(one, 400);
            Services.PLATFORM.setBossesByScanner(false);
            Services.PLATFORM.setMobsByKills(false);
            server.checkSettings();
            double off = time(one, 400);
            TestMod.LOG.info("[CMP] 200 mobs and the Grand Scanner, for each tick of the server: {} ms with everything open, {} ms with unlocking, {} ms at once when all of it is new", text(off / 20), text(on / 20), text(first));
            checks++;
            if (on / 20 > 0.05) wrong.add("too slow: " + on / 20);
        });
        run();
    }

    private double time(Bot bot, int times) {
        long start = System.nanoTime();
        for (int i = 0; i < times; i++) server.tellNews(bot.player);
        return (System.nanoTime() - start) / 1e6 / times;
    }

    private static String text(double ms) {
        return String.format(Locale.ROOT, "%.4f", ms);
    }
}
