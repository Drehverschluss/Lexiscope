package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.EntryList;
import com.drehverschluss.lexiscope.client.EntryList.Section;
import com.drehverschluss.lexiscope.client.EntryNames;
import com.drehverschluss.lexiscope.client.MapStops;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.codex.BossSteps.Step;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.EntryKey;
import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.codex.Sight.Part;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.StepFiles;
import com.drehverschluss.lexiscope.drops.Equipment;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Clue;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.DropItems;
import com.drehverschluss.lexiscope.network.DropsRequest;
import com.drehverschluss.lexiscope.network.DropsRequest.What;
import com.drehverschluss.lexiscope.network.KillCounts;
import com.drehverschluss.lexiscope.network.ListRequest;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobDrops;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.network.TableRequest;
import com.drehverschluss.lexiscope.network.Unlocked;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.progress.Progress;
import com.drehverschluss.lexiscope.scan.ScannerMod;
import com.drehverschluss.lexiscope.scan.Scanners;
import com.drehverschluss.lexiscope.server.CodexServer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Unlocking by scanners, with a mod that only exists in here. */
final class ScanTests {
    private static final ResourceLocation OUTPOST = id("minecraft:pillager_outpost"), VILLAGE = id("minecraft:village_plains"), BASTION = id("minecraft:bastion_remnant");
    /** In two structures at the surface, in one in the Nether, and in none. */
    private static final String BOSS = "scanned", DEEP = "five_e", LOOSE = "five_d";

    private ScanTests() {}

    static void register() {
        TestList.add("scan_steps", helper -> steps());
        TestList.add("scan_every_step_of_a_boss", helper -> with(helper, ScanTests::everyStep));
        TestList.add("scan_nothing_hidden_leaves_the_server", helper -> with(helper, ScanTests::secrets));
        TestList.add("scan_meeting_a_boss", helper -> with(helper, ScanTests::meeting));
        TestList.add("scan_normal_mobs", helper -> with(helper, ScanTests::mobs));
        TestList.add("scan_settings", helper -> with(helper, ScanTests::settings));
        TestList.add("scan_list", ScanTests::list);
        TestList.add("scan_map_button", helper -> stops());
        TestList.add("scan_numbers_are_hidden", ScanTests::numbers);
        TestList.add("scan_speed", helper -> with(helper, ScanTests::speed));
        TestList.add("names_same_in_one_mod", helper -> names());
        TestList.add("strength_with_a_weapon", ScanTests::weapon);
    }

    private static ResourceLocation id(String id) {
        return TestList.id(id);
    }

    /** What the mod with the scanners would do. */
    private static final class Fake implements ScannerMod {
        private final Listener listener = CodexServer.SCANNERS;
        private final Map<UUID, Map<ResourceLocation, Tiers>> tiers = new HashMap<>();
        private final List<Find> finds = new ArrayList<>();
        private boolean active = true;
        private int danger, reach = 20, underground = 3;
        private final Set<ResourceLocation> secret = new HashSet<>();

        private void scan(ServerPlayer player, ResourceLocation structure, int tier, int danger) {
            tiers.computeIfAbsent(player.getUUID(), key -> new HashMap<>()).merge(structure, new Tiers(tier, danger), (a, b) -> new Tiers(Math.max(a.structure(), b.structure()), Math.max(a.danger(), b.danger())));
            listener.raised(player);
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public Map<ResourceLocation, Tiers> tiers(ServerPlayer player) {
            return tiers.getOrDefault(player.getUUID(), Map.of());
        }

        @Override
        public int dangerTierAt(ServerPlayer player, BlockPos pos) {
            return Math.max(Math.abs(pos.getX() - player.getBlockX()), Math.abs(pos.getZ() - player.getBlockZ())) <= reach ? danger : 0;
        }

        @Override
        public int dangerTier(ServerPlayer player) {
            return active ? danger : 0;
        }

        @Override
        public int undergroundDangerTier() {
            return underground;
        }

        @Override
        public boolean isHidden(ResourceLocation structure) {
            return secret.contains(structure);
        }

        @Override
        public List<Find> finds(ServerPlayer player, ResourceLocation structure) {
            return finds.stream().filter(find -> find.structure().equals(structure)).toList();
        }
    }

    private record Run(GameTestHelper helper, CodexServer server, Fake mod, Vec3 place) {
        private CodexMob mob(String id) {
            return TestList.mob(server.codex(), id);
        }

        /** What a player sees of a boss, as letters. */
        private String sees(Bot bot, String id) {
            server.tellNews(bot.player);
            int key = mob(id).key();
            boolean isListed = server.list(bot.player).lines().stream().anyMatch(line -> line.key() == key);
            Optional<MobDetails> details = server.answer(bot.player, new MobRequest(key, false));
            List<CustomPacketPayload> drops = server.answer(bot.player, new DropsRequest(key, What.DROPS.ordinal(), 0, false));
            that(details.isPresent() == isListed && drops.isEmpty() != isListed, "the list and the answers say the same about " + id);
            if (!isListed) return "nothing";
            MobDrops known = (MobDrops) drops.getFirst();
            that(details.get().strength().isPresent() == details.get().sight().has(Part.STRENGTH), "strength only if it is unlocked");
            that(known.lines().isEmpty() != known.sight().has(Part.OWN_DROPS) || mob(id).id().equals(id(DEEP)) || mob(id).id().equals(id(LOOSE)), "drops only if they are unlocked");
            that(known.sight().has(Part.CHANCES) || known.lines().stream().allMatch(line -> line.chance().isEmpty() && line.min() == 0 && line.max() == 0 && line.item().getCount() == 1), "no numbers of drops");
            String all = "name";
            for (Part part : Part.values()) if (part != Part.NAME && details.get().sight().has(part)) all += " " + part.name().toLowerCase(java.util.Locale.ROOT);
            return all.replace(" own_drops common_rows rare_rows", " drops");
        }
    }

    private static final String S1 = "name strength", S2 = S1 + " more_players fight", S3 = S2 + " drops", S4 = S3 + " chances";

    private static void with(GameTestHelper helper, Consumer<Run> test) {
        CodexServer server = TestList.server(helper);
        server.drops().finish();
        Fake mod = new Fake();
        that(!Services.PLATFORM.bossesByScanner(), "off by default");
        try {
            Scanners.set(mod);
            Services.PLATFORM.setBossesByScanner(true);
            server.checkSettings();
            test.accept(new Run(helper, server, mod, helper.absolutePos(new BlockPos(0, 2, 0)).getCenter()));
        } finally {
            Scanners.set(null);
            Services.PLATFORM.setBossesByScanner(false);
            Services.PLATFORM.setMobsByKills(false);
            server.checkSettings();
        }
    }

    private static void steps() {
        equal(StepFiles.ofBosses(), BossSteps.USUAL, "the file of Lexiscope, a broken one changes nothing");
        that(StepFiles.current().broken().stream().anyMatch(broken -> broken.toString().contains("broken_bosses")), "the broken one is known");
        List<EntryFiles.Source> sources = List.of(new EntryFiles.Source(id("one"), "pack", "{\"animals\": [3], \"bosses\": {\"fight\": 1, \"drops\": 4}}"), new EntryFiles.Source(id("two"), "pack", "{\"bosses\": {\"drops\": 2, \"appears\": 3}}"),
                new EntryFiles.Source(id("three"), "pack", "{\"bosses\": {\"chance\": 1}, \"water\": [4]}"), new EntryFiles.Source(id("four"), "pack", "{\"bosses\": [1]}"));
        StepFiles.Loaded read = StepFiles.read(sources, List.of());
        equal(read.broken().size(), 2, "broken: " + read.broken());
        equal(read.steps().size(), 2, "the kills beside a broken block for bosses are fine");
        BossSteps steps = read.bosses();
        equal(Stream.of(Step.values()).map(steps::of).toList(), List.of(3, 1, 2, 1, 2, 4), "every number by itself");
        equal(steps.sight(2, 4, false), Sight.NOTHING, "it takes a structure scanner 3 to see it at all");
        equal(steps.sight(0, 1, true), Sight.of(Part.NAME, Part.STRENGTH, Part.FIGHT), "or a meeting");
        equal(steps.needed(List.of(Step.FIGHT), 3), 3, "what a weaker scanner can't reach needs a better one");
        for (Sight sight : List.of(Sight.ALL, Sight.NOTHING, Sight.afterKills(List.of(1, 5), 1))) that(!sight.isMoreThan(sight), "not more than itself");
    }

    /** The table of the concept, and that a better scanner never takes anything away. */
    private static void everyStep(Run run) {
        try (Bot bot = new Bot(run.helper.getLevel(), "LexiScan", run.place); Bot other = new Bot(run.helper.getLevel(), "LexiOther", run.place)) {
            equal(run.sees(bot, BOSS), "nothing", "without a scanner");
            run.mod.scan(bot.player, OUTPOST, 1, 0);
            equal(run.sees(bot, BOSS), "name", "structure scanner 1");
            run.mod.scan(bot.player, OUTPOST, 4, 0);
            equal(run.sees(bot, BOSS), "name", "structure scanner 4 shows nothing more");
            String[] should = {S1, S2, S3, S4};
            for (int tier = 1; tier <= 4; tier++) {
                run.mod.scan(bot.player, tier % 2 == 0 ? VILLAGE : OUTPOST, tier % 2 == 0 ? 1 : 0, tier);
                equal(run.sees(bot, BOSS), should[tier - 1], "danger scanner " + tier + ", in one of its two structures");
            }
            run.mod.scan(bot.player, OUTPOST, 1, 1);
            equal(run.sees(bot, BOSS), S4, "a weaker one afterwards");
            equal(run.sees(other, BOSS), "nothing", "everybody alone");
            run.mod.scan(other.player, BASTION, 1, 3);
            equal(run.sees(other, DEEP) + ", " + run.sees(other, BOSS), S3 + ", nothing", "in the Nether all three at once");

            // A file of a pack may give a boss another place. What somebody has seen stays.
            CompoundTag saved = Progress.of(run.helper.getLevel().getServer()).save(new CompoundTag(), run.helper.getLevel().registryAccess());
            Progress again = Progress.load(saved);
            equal(again.ofBoss(bot.id(), id(BOSS), BossSteps.USUAL), Sight.ALL, "after a restart");
            equal(again.ofBoss(other.id(), id(DEEP), BossSteps.USUAL), BossSteps.USUAL.sight(1, 3, false), "after a restart");

            run.server.tracker().setKills(other.id(), id(BOSS), 1);
            equal(run.sees(other, BOSS), S4, "a victory shows everything");
            run.mod.tiers.clear();
            run.mod.listener.reset(bot.player);
            run.mod.listener.reset(other.player);
            equal(run.sees(bot, BOSS) + ", " + run.sees(other, DEEP) + ", " + run.sees(other, BOSS), "nothing, nothing, " + S4, "a reset takes the scanners back, victories stay");
            run.mod.scan(bot.player, VILLAGE, 2, 2);
            equal(run.sees(bot, BOSS), S2, "and everything begins again");
            run.server.reset(bot.id(), null);
            equal(run.sees(bot, BOSS), S2, "what the other mod still knows comes back");
        }
    }

    /** Everything that is sent to a player is read, whatever happens around bosses the player does not know. */
    private static void secrets(Run run) {
        ServerLevel level = run.helper.getLevel();
        try (Bot bot = new Bot(level, "LexiSecret", run.place)) {
            bot.received();
            run.server.joined(bot.player);
            run.mod.scan(bot.player, VILLAGE, 1, 0);
            run.server.tellNews(bot.player);
            // Somebody fights bosses nobody has scanned: that changes counters the player must not hear of.
            for (EntityType<?> type : List.of(EntityType.WITHER, BuiltInRegistries.ENTITY_TYPE.get(id(DEEP)))) {
                Mob boss = (Mob) type.create(level);
                boss.moveTo(run.place.x, run.place.y, run.place.z);
                run.server.tracker().damaged(boss, level.damageSources().playerAttack(bot.player));
                run.server.tracker().damaged(bot.player, level.damageSources().mobAttack(boss));
                run.server.tracker().gone(boss);
                boss.discard();
            }
            run.server.tellNews(bot.player);
            run.server.reset(bot.id(), null);
            run.server.tellNews(bot.player);
            List<Integer> hidden = run.server.codex().mobs().stream().filter(mob -> mob.isBoss() && !mob.id().equals(id(BOSS))).map(CodexMob::key).toList();
            that(hidden.size() > 8, "enough bosses to hide");
            List<CustomPacketPayload> sent = bot.received();
            that(sent.size() > 4, "packets: " + sent);
            for (CustomPacketPayload packet : sent) {
                switch (packet) {
                    case CodexList list -> {
                        CodexList read = TestList.overTheWire(run.helper, CodexList.STREAM_CODEC, list, 10_000);
                        equal(read, list, "the list survives the wire");
                        read.lines().forEach(line -> that(!hidden.contains(line.key()), "in the list: " + line));
                        for (Line line : read.lines()) if (line.isHidden()) equal(line, Line.hidden(line.number(), line.tier(), line.clue().orElseThrow()), "a hidden boss has nothing but this");
                        that(read.lines().stream().noneMatch(line -> line.boss() && line.level() > 0), "no levels");
                    }
                    case KillCounts kills -> kills.kills().keySet().forEach(key -> that(!hidden.contains(key), "kills of " + key));
                    case Unlocked unlocked -> that(!hidden.contains(unlocked.entry()), "unlocked " + unlocked);
                    default -> throw new IllegalStateException("nobody has asked for " + packet);
                }
            }
            for (int key : hidden) {
                equal(run.server.answer(bot.player, new MobRequest(key, false)), Optional.empty(), "asking for the details");
                equal(run.server.answer(bot.player, new MobRequest(key, true)), Optional.empty(), "as if somebody was an operator");
                for (What what : What.values()) for (boolean all : new boolean[] {false, true}) equal(run.server.answer(bot.player, new DropsRequest(key, what.ordinal(), 0, all)), List.of(), "asking for " + what);
                equal(run.server.answer(bot.player, new TableRequest(key, "minecraft:entities/wither")), List.of(), "asking for a table");
            }
            that(run.server.answer(bot.player, new MobRequest(EntryKey.hidden(0), false)).isEmpty(), "the number of a hidden one means nothing");
            run.server.asked(bot.player, new ListRequest(true));
            equal(bot.received(), List.of(), "no other list for a usual player");
            // Of a boss that is known, but not what it drops: not even how many rows there are.
            MobDrops drops = (MobDrops) run.server.answer(bot.player, new DropsRequest(run.mob(BOSS).key(), What.DROPS.ordinal(), 0, false)).getFirst();
            equal(List.of(drops.lines(), drops.rows(), drops.power()), List.of(List.of(), List.of(), Optional.empty()), "drops of a boss without danger scanner 3");

            bot.player.setGameMode(GameType.CREATIVE);
            run.server.tellNews(bot.player);
            CodexList open = (CodexList) bot.received().stream().filter(CodexList.class::isInstance).findFirst().orElseThrow();
            that(open.lines().stream().noneMatch(Line::isHidden) && open.scanner().isEmpty(), "in creative mode everything");
            that(run.server.answer(bot.player, new MobRequest(hidden.getFirst(), false)).isPresent(), "and every answer");
            MobDrops whole = (MobDrops) run.server.answer(bot.player, new DropsRequest(run.mob(BOSS).key(), What.DROPS.ordinal(), 0, false)).getFirst();
            that(whole.lines().stream().anyMatch(line -> line.chance().isPresent()), "with chances");
            bot.player.setGameMode(GameType.SURVIVAL);
            run.server.tellNews(bot.player);
            that(bot.received().stream().anyMatch(packet -> packet instanceof CodexList list && list.lines().stream().anyMatch(Line::isHidden)), "hidden again afterwards");

            // An operator who looks at loot tables sees everything, but only for as long as that view is open.
            var ops = level.getServer().getPlayerList().getOps();
            ops.add(new net.minecraft.server.players.ServerOpListEntry(bot.player.getGameProfile(), 2, false));
            try {
                for (boolean all : new boolean[] {true, false}) {
                    run.server.asked(bot.player, new ListRequest(all));
                    CodexList list = (CodexList) bot.received().stream().filter(CodexList.class::isInstance).findFirst().orElseThrow();
                    equal(list.lines().stream().noneMatch(Line::isHidden), all, "the list of an operator, loot tables " + all);
                }
                that(run.server.answer(bot.player, new MobRequest(hidden.getFirst(), true)).isPresent() && run.server.answer(bot.player, new MobRequest(hidden.getFirst(), false)).isEmpty(), "an operator has to ask for it");
            } finally {
                ops.remove(bot.player.getGameProfile());
            }
        }
    }

    private static void meeting(Run run) {
        ServerLevel level = run.helper.getLevel();
        List<Mob> mobs = new ArrayList<>();
        try (Bot bot = new Bot(level, "LexiMeet", run.place)) {
            Mob loose = add(level, LOOSE, run.place.add(5, 0, 0), mobs), boss = add(level, BOSS, run.place.add(3, 0, 3), mobs), wither = (Mob) EntityType.WITHER.create(level);
            equal(run.sees(bot, LOOSE), "nothing", "standing next to it is not enough");
            run.server.tracker().damaged(loose, level.damageSources().playerAttack(bot.player));
            equal(run.sees(bot, LOOSE), "nothing", "and neither is a fight");
            run.mod.danger = 2;
            run.mod.reach = 2;
            equal(run.sees(bot, LOOSE), "nothing", "out of range");
            run.mod.reach = 20;
            equal(run.sees(bot, LOOSE), S2, "in range of danger scanner 2");
            equal(run.sees(bot, BOSS), S2, "the same for a boss that is not in its structure");
            run.mod.danger = 1;
            equal(run.sees(bot, LOOSE), S2, "a weaker one afterwards");
            run.mod.danger = 4;
            run.server.tellNews(bot.player);
            loose.discard();
            run.mod.danger = 0;
            equal(run.sees(bot, LOOSE), S4, "stays when it is gone");
            List<CustomPacketPayload> sent = bot.received();
            List<Unlocked> messages = sent.stream().filter(Unlocked.class::isInstance).map(Unlocked.class::cast).toList();
            equal(messages.stream().map(Unlocked::more).toList(), List.of(1, 1), "two messages for two bosses each");

            // In its structure, and the structure is unknown.
            run.mod.tiers.clear();
            run.mod.listener.reset(bot.player);
            BlockPos inside = plant(level, run.helper.absolutePos(new BlockPos(0, 1, 0)), OUTPOST);
            boss.moveTo(inside, 0, 0);
            run.mod.reach = 300;
            run.mod.danger = 3;
            equal(run.sees(bot, BOSS), "nothing", "at home only its structure counts");
            run.mod.scan(bot.player, OUTPOST, 1, 3);
            equal(run.sees(bot, BOSS), S3, "with its structure");
            wither.discard();
        } finally {
            mobs.forEach(Mob::discard);
            clear(level, run.helper.absolutePos(new BlockPos(0, 1, 0)));
        }
    }

    private static Mob add(ServerLevel level, String id, Vec3 place, List<Mob> to) {
        Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(id(id)).create(level);
        mob.moveTo(place);
        mob.setNoAi(true);
        level.addFreshEntity(mob);
        to.add(mob);
        return mob;
    }

    /** @return a place inside of one of its parts */
    static BlockPos plant(ServerLevel level, BlockPos at, ResourceLocation id) {
        var structure = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(id);
        var chunk = new net.minecraft.world.level.ChunkPos(at);
        var start = structure.generate(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), 1, chunk, 0, level, biome -> true);
        BlockPos inside = start.getPieces().getFirst().getBoundingBox().getCenter();
        var here = new net.minecraft.world.level.ChunkPos(inside);
        level.getChunk(chunk.x, chunk.z).setStartForStructure(structure, start);
        level.getChunk(here.x, here.z).addReferenceForStructure(structure, chunk.toLong());
        return inside;
    }

    private static void clear(ServerLevel level, BlockPos at) {
        var chunk = new net.minecraft.world.level.ChunkPos(at);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            level.getChunk(chunk.x + x, chunk.z + z).setAllStarts(Map.of());
            level.getChunk(chunk.x + x, chunk.z + z).setAllReferences(Map.of());
        }
    }

    private static void mobs(Run run) {
        ServerLevel level = run.helper.getLevel();
        ResourceLocation marked = id("lexiscope_group/marked"), zombie = id("minecraft:zombie"), cow = id("minecraft:cow");
        Services.PLATFORM.setMobsByKills(true);
        run.server.checkSettings();
        List<Mob> mobs = new ArrayList<>();
        try (Bot bot = new Bot(level, "LexiMobs", run.place)) {
            Mob one = EntityType.ZOMBIE.create(level), far = EntityType.COW.create(level);
            one.getPersistentData().putBoolean("lexi.boss", true);
            one.moveTo(run.place.add(4, 0, 0));
            far.moveTo(run.place.add(28, 0, 0));
            for (Mob mob : List.of(one, far)) {
                mob.setNoAi(true);
                level.addFreshEntity(mob);
                mobs.add(mob);
            }
            run.server.tellNews(bot.player);
            equal(known(run, bot, zombie) + known(run, bot, marked) + known(run, bot, cow), 0, "without a scanner");
            bot.received();
            run.mod.danger = 1;
            run.server.tellNews(bot.player);
            equal(List.of(known(run, bot, zombie), known(run, bot, marked), known(run, bot, cow)), List.of(1, 1, 0), "the one in range, also as what it is marked as");
            equal(run.server.progress(bot.id(), zombie).kills(), 0, "the counter stays");
            MobDetails details = run.server.answer(bot.player, new MobRequest(EntryKey.of(EntityType.ZOMBIE), false)).orElseThrow();
            that(details.strength().isPresent() && !details.sight().has(Part.OWN_DROPS), "only the strength");
            equal(bot.received().stream().filter(Unlocked.class::isInstance).count(), 1L, "one message");
            run.server.tellNews(bot.player);
            equal(bot.received(), List.of(), "nothing new afterwards");
            run.mod.active = false;
            far.moveTo(run.place.add(6, 0, 0));
            run.server.tellNews(bot.player);
            equal(known(run, bot, cow), 0, "the scanners are turned off");
        } finally {
            mobs.forEach(Mob::discard);
        }
    }

    private static int known(Run run, Bot bot, ResourceLocation mob) {
        return Progress.of(run.helper.getLevel().getServer()).known(bot.id(), mob);
    }

    private static void settings(Run run) {
        try (Bot bot = new Bot(run.helper.getLevel(), "LexiSet", run.place)) {
            that(run.server.list(bot.player).scanner().isPresent(), "on");
            run.mod.active = false;
            run.server.checkSettings();
            that(run.server.list(bot.player).scanner().isEmpty() && run.sees(bot, BOSS).equals(S4), "scanners turned off: open");
            run.mod.active = true;
            run.server.checkSettings();
            equal(run.sees(bot, BOSS), "nothing", "and on again");
            // Somebody changes the config of the other mod while the server runs.
            for (int tier : new int[] {2, 0, 3}) {
                run.mod.underground = tier;
                run.server.checkSettings();
                equal(run.server.list(bot.player).lines().stream().flatMap(line -> line.clue().stream()).map(Clue::least).collect(Collectors.toSet()), Set.of(1, tier), "the tier that works below ground");
            }
            that(!run.server.list(bot.player).scans(), "scans say nothing about mobs that are open");
            Services.PLATFORM.setMobsByKills(true);
            run.server.checkSettings();
            that(run.server.list(bot.player).scans(), "they count like a kill");
            run.mod.active = false;
            run.server.checkSettings();
            that(!run.server.list(bot.player).scans(), "not while they are turned off");
            run.mod.active = true;
            Services.PLATFORM.setMobsByKills(false);
            run.server.checkSettings();
            Scanners.set(null);
            run.server.checkSettings();
            equal(run.sees(bot, BOSS), S4, "without the mod: open");
            that(run.server.answer(bot.player, new MobRequest(run.mob(BOSS).key(), false)).orElseThrow().finds().isEmpty(), "and no map");
            Scanners.set(new ScannerMod() {
                @Override
                public boolean isActive() {
                    throw new NoSuchMethodError("thrown on purpose by the test");
                }

                @Override
                public int dangerTier(ServerPlayer player) {
                    return 0;
                }

                @Override
                public int undergroundDangerTier() {
                    return 3;
                }

                @Override
                public boolean isHidden(ResourceLocation structure) {
                    return false;
                }

                @Override
                public Map<ResourceLocation, Tiers> tiers(ServerPlayer player) {
                    return Map.of();
                }

                @Override
                public int dangerTierAt(ServerPlayer player, BlockPos pos) {
                    return 0;
                }

                @Override
                public List<Find> finds(ServerPlayer player, ResourceLocation structure) {
                    return List.of();
                }
            });
            run.server.checkSettings();
            that(!Scanners.isThere() && run.sees(bot, BOSS).equals(S4), "a version that does not fit only loses itself");

            // Open, but with a map: the pin and the button are there.
            Scanners.set(run.mod);
            Services.PLATFORM.setBossesByScanner(false);
            run.server.checkSettings();
            MobRequest request = new MobRequest(run.mob(BOSS).key(), false);
            equal(run.server.answer(bot.player, request).orElseThrow().finds(), Optional.of(List.of()), "nothing found");
            ScannerMod.Find find = new ScannerMod.Find(VILLAGE, id("minecraft:overworld"), new BlockPos(1, 2, 3), true);
            run.mod.finds.add(find);
            run.mod.scan(bot.player, VILLAGE, 1, 0);
            run.server.tellNews(bot.player);
            MobDetails details = run.server.answer(bot.player, request).orElseThrow();
            equal(details.finds(), Optional.of(List.of(find)), "found");
            equal(TestList.overTheWire(run.helper, MobDetails.STREAM_CODEC, details, 1000), details, "details with a place");
            equal(run.server.list(bot.player).lines().stream().filter(Line::found).map(Line::id).toList(), List.of(id(BOSS)), "the pin in the list");
            run.mod.secret.add(VILLAGE);
            equal(run.server.answer(bot.player, request).orElseThrow().finds().map(List::size), Optional.of(run.mod.finds.stream().anyMatch(one -> one.structure().equals(OUTPOST)) ? 1 : 0), "its other structure is still one to look for");
            run.mod.secret.add(OUTPOST);
            that(run.server.answer(bot.player, request).orElseThrow().finds().isEmpty(), "a structure that is never shown on the map has no button");
            that(run.server.answer(bot.player, new MobRequest(run.mob(LOOSE).key(), false)).orElseThrow().finds().isEmpty(), "and a boss without a structure neither");

            // Victories from before count.
            run.server.tracker().setKills(bot.id(), id(DEEP), 2);
            bot.received();
            Services.PLATFORM.setBossesByScanner(true);
            run.server.checkSettings();
            equal(run.sees(bot, DEEP) + ", " + run.sees(bot, BOSS) + ", " + run.sees(bot, LOOSE), S4 + ", name, nothing", "switched on later");
            that(bot.received().stream().noneMatch(Unlocked.class::isInstance), "without a message");
        }
    }

    /** The list does not say more about hidden bosses than their tier. */
    private static void list(GameTestHelper helper) {
        Clue clue = new Clue(1, true), deep = new Clue(3, true);
        CodexList list = new CodexList(List.of(ScreenTests.boss(EntityType.WITHER, 6, 300, "Minecraft", "minecraft:the_nether").seen(true, true, Optional.empty()), ScreenTests.boss(EntityType.WARDEN, 3, 0, "Minecraft", "minecraft:overworld").seen(false, false, Optional.of(deep)),
                Line.hidden(0, 3, clue), Line.hidden(1, 3, deep), Line.hidden(2, 0, clue)), Optional.of(BossSteps.USUAL), true);
        equal(TestList.overTheWire(helper, CodexList.STREAM_CODEC, list, 120), list, "over the wire");
        List<Line> sorted = Section.BOSSES.of(list.lines(), ScreenTexts::name);
        equal(sorted.stream().map(Line::tier).toList(), List.of(3, 3, 3, 6, 0), "by tier");
        equal(sorted.stream().map(Line::isHidden).toList(), List.of(false, true, true, false, true), "behind the ones that are known");
        for (String search : List.of("????", "wither", "hidden", "warden", "lexiscope")) that(EntryList.shown(sorted, new EntryList.All(), search, false, line -> false, ScreenTexts::name).stream().noneMatch(Line::isHidden), "no search finds them: " + search);
        equal(EntryList.shown(sorted, new EntryList.Tier(3), "", true, line -> false, ScreenTexts::name).size(), 3, "but every filter they belong to");
        equal(ScreenTexts.name(sorted.get(1)), "????????", "name");
        equal(ScreenTexts.scanner(sorted.get(1), BossSteps.USUAL, "this", Step.FIGHT), "Danger Scanner 2 shows this.", "what is missing");
        equal(ScreenTexts.scanner(sorted.get(2), BossSteps.USUAL, "this", Step.FIGHT), "Danger Scanner 3 shows this.", "down there 2 does not work");
        equal(ScreenTexts.scannerHint(sorted.get(1), BossSteps.USUAL), "Scan its structure with a danger scanner.", "hint");
        equal(ScreenTexts.scannerHint(sorted.get(2), BossSteps.USUAL), "Scan its structure with Danger Scanner 3 or better. Weaker ones don't work there.", "hint below ground");
        equal(ScreenTexts.scannerHint(Line.hidden(0, 1, new Clue(1, false)), BossSteps.USUAL), "Use a danger scanner when you meet it.", "hint without a structure");
        Line never = Line.hidden(0, 1, new Clue(0, true));
        equal(ScreenTexts.scannerHint(never, BossSteps.USUAL) + " " + ScreenTexts.scanner(never, BossSteps.USUAL, "this", Step.FIGHT), "No danger scanner works there. A victory shows it. No danger scanner works there. A victory shows it.", "no tier that would be wrong");
        equal(List.of(ScreenTexts.afterKills(1, false), ScreenTexts.afterKills(1, true), ScreenTexts.afterKills(20, true)), List.of("after 1 kill", "after 1 kill or a scan", "after 20 kills"), "what shows a mob");
    }

    private static void stops() {
        MapStops stops = new MapStops();
        ResourceLocation here = id("minecraft:overworld"), nether = id("minecraft:the_nether");
        ScannerMod.Find a = new ScannerMod.Find(VILLAGE, here, new BlockPos(100, 70, 0), false), b = new ScannerMod.Find(OUTPOST, here, new BlockPos(20, 70, 0), true), c = new ScannerMod.Find(VILLAGE, here, new BlockPos(-300, 70, 0), false),
                away = new ScannerMod.Find(VILLAGE, nether, new BlockPos(1, 70, 0), false);
        equal(stops.state(1, Optional.empty(), here, BlockPos.ZERO).kind(), MapStops.Kind.NONE, "no map");
        equal(stops.state(1, Optional.of(List.of()), here, BlockPos.ZERO).kind(), MapStops.Kind.NOT_FOUND, "nothing found");
        MapStops.State other = stops.state(1, Optional.of(List.of(away)), here, BlockPos.ZERO);
        equal(other.kind() + " " + other.dimension().orElseThrow(), "ELSEWHERE minecraft:the_nether", "another dimension");
        List<ScannerMod.Find> order = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        List<ScannerMod.Find> all = new ArrayList<>(List.of(away, b, c, a));
        for (int i = 0; i < 5; i++) {
            MapStops.State state = stops.state(1, Optional.of(all), here, BlockPos.ZERO);
            order.add(state.next().orElseThrow());
            texts.add(state.number() + "/" + state.count());
            stops.show(state.next().get());
        }
        equal(order, List.of(a, c, b, a, c), "the next one that is not done, then the ones that are, then again");
        equal(texts, List.of("1/3", "2/3", "3/3", "1/3", "2/3"), "1 of 3");
        stops = new MapStops();
        stops.show(stops.state(1, Optional.of(all), here, BlockPos.ZERO).next().orElseThrow());
        // On the map the player marks the first one as done: now it is the last one of the order.
        all.set(3, new ScannerMod.Find(a.structure(), here, a.pos(), true));
        equal(stops.state(1, Optional.of(all), here, BlockPos.ZERO).next().orElseThrow(), c, "nothing is left out");
        equal(stops.state(2, Optional.of(all), here, BlockPos.ZERO).number(), 1, "another entry begins again");
    }

    private static void numbers(GameTestHelper helper) {
        CodexServer server = TestList.server(helper);
        server.drops().finish();
        var whole = server.drops().of(TestList.mob(server.codex(), BOSS)).orElseThrow();
        var blurred = whole.withoutNumbers();
        equal(whole.lines().stream().map(line -> line.item().getItem()).limit(3).toList(), List.of(Items.STICK, Items.APPLE, Items.DIAMOND), "what comes most often is first");
        equal(blurred.lines().stream().map(line -> line.item().getItem()).limit(3).toList(), List.of(Items.APPLE, Items.DIAMOND, Items.STICK), "not if nobody may know that");
        that(blurred.lines().stream().allMatch(line -> line.chance().isEmpty() && line.amount().equals(Range.of(0)) && line.average() == 0), "no numbers in the lines");
        var rows = server.drops().of(TestList.mob(server.codex(), "tagged")).orElseThrow();
        that(!rows.rows().isEmpty(), "a boss with rows");
        for (var row : rows.withoutNumbers().rows()) that(row.chance().isEmpty() && row.amount().equals(Range.of(0)) && row.items().stream().allMatch(item -> item.chance().isEmpty()), "no numbers in the rows");
        DropItems items = DropItems.of(1, 0, rows.withoutNumbers().rows().getFirst()).getFirst();
        that(items.items().stream().allMatch(item -> item.chance().isEmpty()), "nor in what is sent of them");
    }

    /** 200 mobs around a player who holds a danger scanner. */
    private static void speed(Run run) {
        ServerLevel level = run.helper.getLevel();
        Services.PLATFORM.setMobsByKills(true);
        run.server.checkSettings();
        List<Mob> mobs = new ArrayList<>();
        try (Bot bot = new Bot(level, "LexiSpeed", run.place)) {
            for (int i = 0; i < 200; i++) {
                Mob mob = (Mob) List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.COW, EntityType.SPIDER).get(i % 4).create(level);
                mob.moveTo(run.place.add(i % 14 - 7, 0, i / 14 - 7));
                level.addFreshEntity(mob);
                mobs.add(mob);
            }
            run.mod.danger = 1;
            double first = time(() -> run.server.tellNews(bot.player));
            for (int i = 0; i < 200; i++) run.server.tellNews(bot.player);
            double later = time(() -> { for (int i = 0; i < 100; i++) run.server.tellNews(bot.player); }) / 100;
            TestMod.LOG.info("A second of scanning with 200 mobs: {} ms at first, {} ms later", String.format(java.util.Locale.ROOT, "%.3f", first), String.format(java.util.Locale.ROOT, "%.3f", later));
            that(later < 2, "far too slow: " + later + " ms");
        } finally {
            mobs.forEach(Mob::discard);
        }
    }

    private static double time(Runnable action) {
        long start = System.nanoTime();
        action.run();
        return (System.nanoTime() - start) / 1e6;
    }

    private static void names() {
        equal(EntryNames.words(List.of("campamazon", "amazon")), List.of("Camp", ""), "the raiders of MineColonies");
        equal(EntryNames.words(List.of("campnorsemenarcher", "norsemenarcher")), List.of("Camp", ""), "another one");
        equal(EntryNames.words(List.of("umvuthana", "umvuthana_follower_player", "umvuthana_follower_raptor")), List.of("", "Follower Player", "Follower Raptor"), "three of them");
        equal(EntryNames.words(List.of("big_red_crab", "small_red_crab")), List.of("Big", "Small"), "both have something of their own");
        equal(EntryNames.words(List.of("abc", "xyz")), List.of("Abc", "Xyz"), "nothing in common");
        List<Object> sent = new ArrayList<>();
        try {
            ClientCodex.joined(sent::add);
            // The same mob in one mod, twice, and once in another mod.
            Line one = ScreenTests.boss(EntityType.ZOMBIE, 0, 0, "A", "minecraft:overworld"), two = ScreenTests.boss(EntityType.HUSK, 0, 0, "A", "minecraft:overworld");
            ClientCodex.receive(new CodexList(List.of(one, two), Optional.empty(), false));
            equal(ScreenTexts.name(one) + ", " + ScreenTexts.name(two), "Zombie, Husk", "other names stay");
        } finally {
            ClientCodex.left();
        }
    }

    private static void weapon(GameTestHelper helper) {
        Map<String, String> should = Map.of("wither_skeleton", "stone_sword", "piglin_brute", "golden_axe", "vindicator", "iron_axe", "zombie", "-", "cow", "-", "skeleton", "bow");
        should.forEach((name, item) -> {
            Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(id("minecraft:" + name)).create(helper.getLevel());
            equal(Equipment.weapon(mob).map(weapon -> BuiltInRegistries.ITEM.getKey(weapon.most().getItem()).getPath()).orElse("-"), item, "in the hand of a " + name);
            that(mob.getMainHandItem().isEmpty(), "the mob in memory is as before");
            mob.discard();
        });
        equal(TestList.strength(helper, "minecraft:wither_skeleton").attack().orElseThrow(), Range.of(8), "a file already has the weapon in it");
    }
}
