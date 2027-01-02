package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.MobEntry;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.learn.Adjustment;
import com.drehverschluss.lexiscope.learn.Encounters;
import com.drehverschluss.lexiscope.learn.WorldKnowledge;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.places.Spot;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthCalculator;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.EventHooks;

/**
 * Real mobs against the calculation, with Dynamic Difficulty, Dungeon Difficulty and Apotheosis as far as they are installed ({@code -Plexiscope.mods=level,dungeon,apoth}).
 * Without any of them there is nothing to compare that {@link RealMobs} does not compare already.
 */
final class CompatTests {
    private static final int EACH = 6;
    private static final boolean APOTHEOSIS = ModList.get().isLoaded("apotheosis"), ANY = APOTHEOSIS || ModList.get().isLoaded("dynamic_difficulty") || ModList.get().isLoaded("dungeon_difficulty");
    /** Hurt others in another way than {@code doHurtTarget}, see {@link RealMobs}. */
    private static final Set<String> OTHER_WAY = Set.of("goat", "ender_dragon", "pufferfish");

    private CompatTests() {}

    static void register() {
        if (ModList.get().isLoaded("cataclysm")) {
            TestList.add("files_of_boss_mods", CompatTests::bossFiles);
            TestList.add("files_mobs_saved_in_structures", CompatTests::templates);
            TestList.add("files_companions_of_boss_mods", CompatTests::companions);
        }
        if (!ANY) return;
        for (int tier : APOTHEOSIS ? new int[] {0, 1, 3, 4} : new int[] {0}) for (int players : new int[] {1, 2})
            TestList.add("compat_real_mobs_tier_" + tier + "_players_" + players, helper -> compare(helper, tier, players));
        TestList.add("compat_nothing_known_is_learned", CompatTests::nothingLearned);
        TestList.add("compat_bosses_at_home", CompatTests::home);
        if (APOTHEOSIS) TestList.add("compat_everybody_has_an_own_world_tier", CompatTests::ownTier);
        if (APOTHEOSIS) TestList.add("compat_elites_and_invaders", CompatTests::extras);
        if (ModList.get().isLoaded("dungeon_difficulty")) TestList.add("compat_more_players", CompatTests::morePlayers);
    }

    /** With the boss mods: every file fits to its mod, and every boss has a place, a text and the right group. */
    private static void bossFiles(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        int bosses = 0;
        for (EntryFiles.Merged files : EntryFiles.all()) {
            ResourceLocation id = files.entry().entity();
            if (id.getNamespace().equals("minecraft") || id.getNamespace().startsWith(TestMod.ID)) continue;
            CodexMob mob = TestList.codex(helper).get(id).orElse(null);
            if (mob == null) wrong.add(id + " is not in the codex");
            else if (files.entry().places().isPresent()) {
                bosses++;
                // Most of the structures can't be built in the flat world of the tests, so only the ids are checked.
                var registries = helper.getLevel().registryAccess();
                for (MobEntry.Place place : files.entry().places().get()) if (place.type() == MobEntry.Place.Kind.STRUCTURE) {
                    Structure structure = registries.registryOrThrow(Registries.STRUCTURE).get(place.id().orElseThrow());
                    ServerLevel level = helper.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, place.dimension().orElseThrow()));
                    if (structure == null) wrong.add(id + ": there is no structure " + place.id().get());
                    // The test server only has the dimensions of the game.
                    else if (level == null && place.dimension().get().getNamespace().equals("minecraft")) wrong.add(id + ": there is no dimension " + place.dimension().get());
                    else if (level != null && level != helper.getLevel() && structure.biomes().stream().noneMatch(level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes()::contains)) wrong.add(id + ": " + place + " is not in this dimension");
                } else if (place.type() == MobEntry.Place.Kind.BIOME && !registries.registryOrThrow(Registries.BIOME).containsKey(place.id().orElseThrow())) wrong.add(id + ": there is no biome " + place.id().get());
                if (!mob.isBoss()) wrong.add(id + " is no boss");
                if (ScreenTexts.fight(mob.type()).isEmpty()) wrong.add(id + " has no text");
            }
        }
        for (CodexMob mob : TestList.codex(helper).mobs()) if (mob.isBoss() && !mob.id().getNamespace().startsWith(TestMod.ID) && mob.files().flatMap(files -> files.entry().places()).isEmpty()) wrong.add(mob.id() + " is a boss without a file");
        that(!TestList.mob(TestList.codex(helper), "remnants:burial_guardian").isBoss(), "the burial guardian is no boss");
        TestMod.LOG.info("[CMP] {} bosses with files, wrong: {}", bosses, wrong);
        equal(wrong, List.of(), "files that don't fit");
    }

    /** Whatever can have an owner kills a boss and a cow for a player. */
    private static void companions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 place = helper.absolutePos(new BlockPos(0, 1, 0)).getCenter();
        Map<String, List<String>> results = new java.util.TreeMap<>();
        List<String> wrong = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            String id = EntityType.getKey(type).toString();
            if (id.startsWith("minecraft:") || id.startsWith(TestMod.ID)) continue;
            Entity raw = type.create(level);
            if (!(raw instanceof LivingEntity companion) || !(raw instanceof OwnableEntity || raw instanceof TraceableEntity)) {
                if (raw != null) raw.discard();
                continue;
            }
            try (Bot bot = new Bot(level, "LexiOwner", place)) {
                CompoundTag tag = companion.saveWithoutId(new CompoundTag());
                for (String key : List.of("Owner", "OwnerUUID")) tag.putUUID(key, bot.id());
                companion.load(tag);
                companion.moveTo(place.x, place.y, place.z);
                if ((raw instanceof OwnableEntity owned ? owned.getOwner() : ((TraceableEntity) raw).getOwner()) != bot.player) {
                    results.computeIfAbsent("no owner this way", key -> new ArrayList<>()).add(id);
                    continue;
                }
                int[] kills = new int[2];
                String[] victims = {TestMod.ID + ":five_e", "minecraft:cow"};
                for (int i = 0; i < 2; i++) {
                    Mob victim = (Mob) BuiltInRegistries.ENTITY_TYPE.get(TestList.id(victims[i])).create(level);
                    victim.moveTo(place);
                    level.addFreshEntity(victim);
                    for (int hit = 0; hit < 40 && victim.isAlive(); hit++) Bot.hit(victim, level.damageSources().mobAttack(companion), 5);
                    kills[i] = TestList.server(helper).progress(bot.id(), TestList.id(victims[i])).kills();
                    victim.discard();
                }
                results.computeIfAbsent("boss " + kills[0] + ", cow " + kills[1] + (companion instanceof TamableAnimal ? ", tamed" : ", summoned"), key -> new ArrayList<>()).add(id);
                if (kills[0] != 1) wrong.add(id);
            } catch (RuntimeException e) {
                results.computeIfAbsent("error " + e, key -> new ArrayList<>()).add(id);
            } finally {
                companion.discard();
            }
        }
        results.forEach((what, who) -> TestMod.LOG.info("[CMP] companions, {}: {}", what, who));
        equal(wrong, List.of(), "companions whose victory over a boss does not count");
    }

    /** A structure can have a mob in it that was saved with other values than a new one has. */
    private static void templates(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> other = new ArrayList<>();
        int seen = 0;
        for (ResourceLocation id : level.getStructureManager().listTemplates().filter(one -> Set.of("cataclysm", "mowziesmobs", "friendsandfoes", "remnant_bosses", "loot_n_explore").contains(one.getNamespace())).toList()) {
            for (Tag one : level.getStructureManager().get(id).orElseThrow().save(new CompoundTag()).getList("entities", Tag.TAG_COMPOUND)) {
                Entity entity = EntityType.create(((CompoundTag) one).getCompound("nbt"), level).orElse(null);
                if (!(entity instanceof Mob mob) || TestList.codex(helper).get(mob.getType()).filter(CodexMob::isBoss).isEmpty()) continue;
                seen++;
                Mob fresh = (Mob) mob.getType().create(level);
                for (Holder<Attribute> attribute : List.of(Attributes.MAX_HEALTH, Attributes.ARMOR, Attributes.ATTACK_DAMAGE))
                    if (fresh.getAttributes().hasAttribute(attribute) && fresh.getAttributeValue(attribute) != mob.getAttributeValue(attribute))
                        other.add(id + " " + EntityType.getKey(mob.getType()) + " " + attribute.unwrapKey().orElseThrow().location().getPath() + " " + mob.getAttributeValue(attribute) + " instead of " + fresh.getAttributeValue(attribute));
                fresh.discard();
                mob.discard();
            }
        }
        TestMod.LOG.info("[CMP] {} bosses saved in structures, other values: {}", seen, other);
    }

    private static MobDetails ask(GameTestHelper helper, Bot bot, CodexMob mob) {
        return TestList.server(helper).answer(bot.player, new MobRequest(mob.key(), false)).orElseThrow();
    }

    /** Both ask in the same moment. */
    private static void ownTier(GameTestHelper helper) {
        Vec3 place = helper.absolutePos(new BlockPos(0, 1, 0)).getCenter();
        try (Bot haven = new Bot(helper.getLevel(), "LexiHaven", place); Bot pinnacle = new Bot(helper.getLevel(), "LexiPinnacle", place.add(2, 0, 0))) {
            CompatWorld.tier(haven.player, 0);
            CompatWorld.tier(pinnacle.player, 4);
            for (String id : List.of("minecraft:zombie", "minecraft:wither", "minecraft:ender_dragon")) {
                CodexMob mob = TestList.mob(TestList.codex(helper), id);
                MobDetails low = ask(helper, haven, mob), high = ask(helper, pinnacle, mob);
                equal(high.strength().orElseThrow().armor().max() - low.strength().orElseThrow().armor().max(), 16.0, id + ": armor of Pinnacle");
                that(high.strength().get().parts().stream().anyMatch(part -> part.name().getString().equals("World Tier Pinnacle") && part.armor().equals(Range.of(16))), id + ": the part is named: " + high.strength().get().parts());
                that(high.strength().get().notes().stream().anyMatch(note -> note.stat().equals("armor")), id + ": damage reduction is mentioned");
                equal(ask(helper, haven, mob), low, id + ": the same again");
            }
            MobDetails zombie = ask(helper, pinnacle, TestList.mob(TestList.codex(helper), "minecraft:zombie"));
            that(ScreenTexts.here(zombie.here().orElseThrow(), Locale.US).endsWith("World Tier Pinnacle."), "the line with the place: " + ScreenTexts.here(zombie.here().get(), Locale.US));
        }
    }

    /** Mobs that appeared for another player with another World Tier and at another place than where they are fought. Nothing of that is unknown. */
    private static void nothingLearned(GameTestHelper helper) {
        ServerLevel over = helper.getLevel(), nether = over.getServer().getLevel(Level.NETHER);
        BlockPos here = helper.absolutePos(new BlockPos(0, 1, 0)), far = new BlockPos(1000, 70, 1000);
        nether.getChunk(far);
        WorldKnowledge knowledge = new WorldKnowledge();
        Encounters encounters = new Encounters(knowledge);
        Set<Entity> before = RealMobs.entities(nether);
        List<String> learned = new ArrayList<>();
        try (Bot bot = new Bot(nether, "LexiLearns", far.getCenter())) {
            if (APOTHEOSIS) CompatWorld.tier(bot.player, 3);
            before.addAll(RealMobs.entities(nether));
            for (CodexMob entry : TestList.codex(helper).mobs()) {
                if (entry.id().getNamespace().startsWith(TestMod.ID)) continue;
                for (int i = 0, tries = 0; i < (entry.isBoss() ? 1 : 3) && tries < 30; tries++) {
                    Mob mob = (Mob) entry.type().create(nether);
                    mob.moveTo(far, 0, 0);
                    appear(entry, mob, nether, far);
                    if (!nether.addFreshEntity(mob)) continue;
                    if (isUsual(mob)) {
                        i++;
                        encounters.compare(entry, mob, StrengthCalculator.plain(entry, Spot.at(over, here), null).orElseThrow());
                    }
                    mob.discard();
                }
                if (!knowledge.adjustment(entry.id()).equals(Adjustment.NONE)) learned.add(entry.id() + " " + knowledge.adjustment(entry.id()));
            }
        } finally {
            for (Entity entity : RealMobs.entities(nether)) if (!before.contains(entity)) entity.discard();
        }
        TestMod.LOG.info("[CMP] {} mobs would be shown as adjusted: {}", learned.size(), learned);
        equal(learned.stream().filter(one -> one.startsWith("minecraft:")).toList(), List.of(), "vanilla mobs that would be shown as adjusted");
    }

    /** Wherever somebody asks, a boss has the values of its own place. */
    private static void home(GameTestHelper helper) {
        ServerLevel over = helper.getLevel(), end = over.getServer().getLevel(Level.END);
        BlockPos middle = new BlockPos(0, 64, 0);
        end.getChunk(middle);
        CodexMob dragon = TestList.mob(TestList.codex(helper), "minecraft:ender_dragon");
        try (Bot bot = new Bot(over, "LexiHome", helper.absolutePos(new BlockPos(0, 1, 0)).getCenter())) {
            Strength asked = ask(helper, bot, dragon).strength().orElseThrow(), there = StrengthCalculator.calculate(dragon, List.of(Spot.at(end, middle)), bot.player, Adjustment.NONE).orElseThrow();
            equal(asked.health() + " " + asked.armor() + " " + asked.attack(), there.health() + " " + there.armor() + " " + there.attack(), "the dragon in the End");
            that(asked.attack().equals(Optional.of(new Range(5, 10))), "its damage is fixed in the code: " + asked.attack());
            Set<String> wide = new java.util.TreeSet<>();
            for (CodexMob boss : TestList.codex(helper).mobs()) if (boss.isBoss() && !boss.id().getNamespace().startsWith(TestMod.ID))
                ask(helper, bot, boss).strength().filter(strength -> !strength.health().isFixed() || strength.level().filter(level -> !level.isFixed()).isPresent())
                        .ifPresent(strength -> wide.add(boss.id() + " level " + strength.level().map(Range::toString).orElse("-") + " health " + strength.health()));
            TestMod.LOG.info("[CMP] bosses with a range: {}", wide);
        }
    }

    private static void morePlayers(GameTestHelper helper) {
        CodexMob warden = TestList.mob(TestList.codex(helper), "minecraft:warden");
        Vec3 place = helper.absolutePos(new BlockPos(0, 1, 0)).getCenter();
        List<Bot> bots = new ArrayList<>();
        try {
            List<Strength> all = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                bots.add(new Bot(helper.getLevel(), "LexiMore" + i, place));
                all.add(ask(helper, bots.getFirst(), warden).strength().orElseThrow());
            }
            TestMod.LOG.info("[CMP] {}", ScreenTexts.perPlayer(all.getFirst().perPlayer().orElseThrow(), Locale.US));
            for (int i = 0; i < 4; i++) {
                Strength.PerPlayer more = all.get(i).perPlayer().orElseThrow();
                equal(more.players(), i + 1, "players");
                that(Math.abs(all.get(i).health().max() + more.health().max() - all.get(i + 1).health().max()) < 0.01, "what was promised for player " + (i + 2) + ": " + more + ", " + all.get(i).health() + ", " + all.get(i + 1).health());
                that(Math.abs(all.get(i).attack().orElseThrow().max() * (1 + more.attack()) - all.get(i + 1).attack().orElseThrow().max()) < 0.01, "the attack for player " + (i + 2));
            }
            equal(all.get(6).health(), all.get(4).health(), "more than the most players change nothing");
            that(ScreenTexts.perPlayer(all.get(6).perPlayer().orElseThrow(), Locale.US).equals("For 7 players. More players change nothing."), "and the text says so: " + ScreenTexts.perPlayer(all.get(6).perPlayer().get(), Locale.US));
        } finally {
            bots.forEach(Bot::close);
        }
    }

    /** Real elites and invaders have at least what is promised for all of them. */
    private static void extras(GameTestHelper helper) {
        try (Bot bot = new Bot(helper.getLevel(), "LexiExtras", helper.absolutePos(new BlockPos(0, 1, 0)).getCenter())) {
            for (int tier = 0; tier < 5; tier++) {
                CompatWorld.tier(bot.player, tier);
                List<StrengthSource.Extra> elites = StrengthSources.extras("apoth.miniboss", bot.player), invaders = StrengthSources.extras("apoth.boss", bot.player);
                TestMod.LOG.info("[CMP] World Tier {}: elites {}, invaders {}", tier, elites, invaders);
                that(!invaders.isEmpty(), "invaders in tier " + tier);
                CompatWorld.check(bot.player, invaders, elites);
            }
            equal(StrengthSources.extras("something else", bot.player), List.of(), "unknown marker");
        }
    }

    private static boolean isUsual(Mob mob) {
        return mob.getPersistentData().getAllKeys().stream().noneMatch(key -> key.startsWith("apoth.boss") || key.startsWith("apoth.miniboss")) && mob.getMainHandItem().getComponentsPatch().isEmpty();
    }

    record Where(String name, ServerLevel level, BlockPos place, Runnable clear) {}

    static List<Where> places(GameTestHelper helper) {
        ServerLevel over = helper.getLevel(), nether = over.getServer().getLevel(Level.NETHER), end = over.getServer().getLevel(Level.END);
        BlockPos here = helper.absolutePos(new BlockPos(0, 1, 0)), far = new BlockPos(1000, 70, 1000);
        List<Where> all = new ArrayList<>(List.of(new Where("overworld", over, here, () -> {}), new Where("nether", nether, far, () -> {}), new Where("end", end, far, () -> {})));
        all.add(planted(helper, "dungeon 3", over, here.offset(400, 0, 400), "minecraft:ancient_city"));
        all.add(planted(helper, "nether dungeon 4", nether, new BlockPos(3000, 70, 3000), "minecraft:bastion_remnant"));
        if (ModList.get().isLoaded("cataclysm")) all.add(planted(helper, "boss arena", nether, new BlockPos(5000, 70, 5000), "cataclysm:burning_arena"));
        return all;
    }

    /** A place inside of this structure, as if the world had been generated with it. Its parts are the ones of an outpost, nobody looks at them. */
    private static Where planted(GameTestHelper helper, String name, ServerLevel level, BlockPos place, String id) {
        ServerLevel over = helper.getLevel();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Structure structure = registry.get(TestList.id(id));
        that(structure != null, id + " is there");
        ChunkPos chunk = new ChunkPos(place);
        StructureStart parts = registry.get(TestList.id("minecraft:pillager_outpost")).generate(over.registryAccess(), over.getChunkSource().getGenerator(), over.getChunkSource().getGenerator().getBiomeSource(),
                over.getChunkSource().randomState(), over.getStructureManager(), 1, chunk, 0, over, biome -> true);
        // The flat world of the tests lies below the Nether, and out there no loot condition about a place is ever true.
        int up = level.getMinBuildHeight() - over.getMinBuildHeight();
        parts.getPieces().forEach(piece -> piece.move(0, up, 0));
        StructureStart start = new StructureStart(structure, chunk, 0, new PiecesContainer(parts.getPieces()));
        BlockPos inside = start.getPieces().getFirst().getBoundingBox().getCenter();
        ChunkPos here = new ChunkPos(inside);
        level.getChunk(chunk.x, chunk.z).setStartForStructure(structure, start);
        level.getChunk(here.x, here.z).addReferenceForStructure(structure, chunk.toLong());
        return new Where(name, level, inside, () -> {
            level.getChunk(chunk.x, chunk.z).setAllStarts(Map.of());
            level.getChunk(here.x, here.z).setAllReferences(Map.of());
        });
    }

    private static void compare(GameTestHelper helper, int tier, int players) {
        List<String> wrong = new ArrayList<>(), table = new ArrayList<>();
        int mobs = 0, bosses = 0;
        long nanos = 0;
        List<Where> places = places(helper);
        for (Where where : places) {
            where.level.getChunk(where.place);
            Set<Entity> before = RealMobs.entities(where.level);
            List<Bot> bots = new ArrayList<>();
            try {
                for (int i = 0; i < players; i++) {
                    // The second one has another World Tier, and is far away so that the first one counts.
                    Bot bot = new Bot(where.level, "LexiTier" + i, where.place.getCenter().add(i * 300, 0, 0));
                    bots.add(bot);
                    if (APOTHEOSIS) CompatWorld.tier(bot.player, i == 0 ? tier : (tier + 2) % 5);
                }
                before.addAll(RealMobs.entities(where.level));
                for (CodexMob entry : TestList.codex(helper).mobs()) {
                    if (entry.id().getNamespace().equals(TestMod.ID) || entry.id().getNamespace().equals(TestMod.OTHER_NAMESPACE)) continue;
                    long start = System.nanoTime();
                    Strength shown = StrengthCalculator.calculate(entry, List.of(Spot.at(where.level, where.place)), bots.getFirst().player, Adjustment.NONE).orElseThrow(() -> new IllegalStateException("no values for " + entry.id()));
                    nanos += System.nanoTime() - start;
                    Map<String, Range> real = real(entry, shown, where);
                    if (entry.isBoss()) bosses++;
                    else mobs++;
                    Map<String, Range> expected = new LinkedHashMap<>(Map.of("health", shown.health(), "armor", shown.armor(), "toughness", shown.toughness()));
                    shown.attack().ifPresent(attack -> expected.put("attack", attack));
                    real.forEach((what, seen) -> {
                        Range calculated = expected.get(what);
                        boolean fits = calculated != null && seen.min() >= calculated.min() - 0.011 && seen.max() <= calculated.max() + 0.011;
                        String line = String.join(";", where.name, String.valueOf(tier), String.valueOf(players), entry.id().toString(), entry.isBoss() ? "boss" : "mob", shown.level().map(Range::toString).orElse("-"), what,
                                String.valueOf(calculated), seen.toString(), fits ? "ok" : "WRONG");
                        table.add(line);
                        if (!fits) wrong.add(line);
                    });
                }
            } finally {
                for (Entity entity : RealMobs.entities(where.level)) if (!before.contains(entity)) entity.discard();
                bots.forEach(Bot::close);
                where.clear.run();
            }
        }
        write("compare-" + tier + "-" + players + ".csv", table);
        TestMod.LOG.info("[CMP] World Tier {}, {} players: {} mobs and {} bosses at {} places, {} wrong, {} values, {} ms for all calculations", tier, players, mobs / places.size(), bosses / places.size(), places.size(), wrong.size(), table.size(), nanos / 1_000_000);
        wrong.stream().limit(25).forEach(line -> TestMod.LOG.info("[CMP] {}", line));
        equal(wrong.size(), 0, "values that don't fit");
    }

    private static void write(String name, List<String> lines) {
        try {
            Files.write(Path.of(name), lines);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Range> real(CodexMob entry, Strength shown, Where where) {
        Map<String, Range> seen = new LinkedHashMap<>();
        boolean isVanilla = entry.id().getNamespace().equals("minecraft");
        boolean hits = shown.attack().isPresent() && shown.attackKinds().contains(AttackKind.MELEE) && !OTHER_WAY.contains(entry.id().getPath()) && isVanilla;
        // Damage that is fixed in the code has nothing to do with the attack damage of the mob.
        boolean isFixed = entry.files().flatMap(files -> files.entry().hits()).filter(all -> all.stream().allMatch(hit -> hit.times().max() == 0)).isPresent();
        boolean isRolled = entry.files().flatMap(files -> files.entry().hits()).filter(all -> all.stream().anyMatch(hit -> !hit.times().isFixed())).isPresent();
        for (int i = 0, tries = 0; i < EACH && tries < 40; tries++) {
            Mob mob = (Mob) entry.type().create(where.level);
            mob.moveTo(where.place, 0, 0);
            appear(entry, mob, where.level, where.place);
            if (!where.level.addFreshEntity(mob)) continue; // an invader of Apotheosis has come instead
            // Weapons only count from the first tick on. The frost monarch takes his staff at the end of his entrance, eleven seconds later.
            if (entry.id().getPath().equals("frost_monarch")) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("loot_n_explore:monarchs_frost_staff"))));
            if (isVanilla) mob.tick();
            // Bosses of mods do not tick here: they load chunks around them, and the server then never stops.
            else if (entry.isBoss()) mob.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> Optional.ofNullable(mob.getAttribute(attribute)).ifPresent(own -> own.addOrUpdateTransientModifier(modifier)));
            mob.moveTo(where.place, 0, 0);
            // Elites, invaders and weapons of Apotheosis are no usual mobs.
            if (isUsual(mob)) {
                i++;
                add(seen, "health", value(mob, Attributes.MAX_HEALTH));
                add(seen, "armor", value(mob, Attributes.ARMOR));
                add(seen, "toughness", value(mob, Attributes.ARMOR_TOUGHNESS));
                if (hits) {
                    // With Apothic Attributes five of a hundred hits are critical, and piercing makes hits on somebody without armor stronger. Both is no part of the value that is shown.
                    for (String other : List.of("crit_chance", "armor_pierce")) BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.fromNamespaceAndPath("apothic_attributes", other))
                            .filter(attribute -> mob.getAttributes().hasAttribute(attribute)).map(mob::getAttribute).ifPresent(attribute -> {
                                attribute.removeModifiers();
                                attribute.setBaseValue(0);
                            });
                    add(seen, "attack", RealMobs.hit(mob, where.level, where.place));
                } else if (shown.attack().isPresent() && mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) && !isVanilla && !isFixed && !isRolled) add(seen, "attack", value(mob, Attributes.ATTACK_DAMAGE));
            }
            mob.discard();
        }
        return seen;
    }

    /** What the game does when a mob appears, before it enters the world. */
    private static void appear(CodexMob entry, Mob mob, ServerLevel level, BlockPos place) {
        // The crown puts the frost monarch into the world without this.
        if (!entry.id().getPath().equals("frost_monarch")) EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(place), MobSpawnType.NATURAL, null);
        mob.moveTo(place, 0, 0); // some look for a place at the ceiling
    }

    private static void add(Map<String, Range> seen, String what, double value) {
        seen.merge(what, Range.of(value), Range::with);
    }

    /** Without worn armor. */
    private static double value(Mob mob, Holder<Attribute> attribute) {
        AttributeInstance copy = new AttributeInstance(attribute, changed -> {});
        copy.replaceFrom(mob.getAttribute(attribute));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack item = mob.getItemBySlot(slot);
            if (slot != EquipmentSlot.MAINHAND) item.forEachModifier(slot, (of, modifier) -> Optional.of(of).filter(attribute::equals).ifPresent(own -> copy.removeModifier(modifier.id())));
        }
        return copy.getValue();
    }
}
