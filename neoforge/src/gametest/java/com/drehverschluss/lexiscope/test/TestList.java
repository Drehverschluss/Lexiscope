package com.drehverschluss.lexiscope.test;

import com.drehverschluss.lexiscope.Names;
import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.EntryKey;
import com.drehverschluss.lexiscope.codex.FoundBy;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.MobEntry;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.KillCounts;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.places.Spot;
import com.drehverschluss.lexiscope.server.CodexServer;
import com.drehverschluss.lexiscope.server.RequestLimit;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.network.connection.ConnectionType;
import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

/** All fixed tests, without a window. */
@GameTestHolder(TestMod.ID)
public final class TestList {
    private static final List<TestFunction> TESTS = new ArrayList<>();

    private TestList() {}

    /** Every test runs within one tick, so no two tests ever see each other. */
    static void add(String name, Consumer<GameTestHelper> test) {
        if (!name.startsWith(System.getProperty("lexiscope.only", ""))) return;
        TESTS.add(new TestFunction("lexiscope", name, TestMod.ID + ":empty", 100, 0, true, helper -> {
            try {
                test.accept(helper);
            } catch (RuntimeException | Error e) {
                TestMod.LOG.error("[FAIL] {}", name, e);
                throw e;
            }
            helper.succeed();
        }));
    }

    /** One that takes time and says itself when it is done. */
    static void addLong(String name, int ticks, Consumer<GameTestHelper> test) {
        if (name.startsWith(System.getProperty("lexiscope.only", ""))) TESTS.add(new TestFunction("lexiscope_" + name, name, TestMod.ID + ":empty", ticks, 0, true, test));
    }

    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        TESTS.clear();
        add("files_every_field", helper -> everyField());
        add("files_broken_ones_only_lose_themselves", helper -> brokenFiles());
        add("files_later_ones_replace_single_fields", TestList::severalFiles);
        add("files_of_boss_checklist_additions", helper -> oldFiles());
        add("names_of_mods_without_version", helper -> modNames());
        add("find_tag_before_file", helper -> tagBeforeFile(codex(helper)));
        add("find_boss_bar_with_five_and_six_kinds", helper -> bossBars(codex(helper)));
        add("find_vanilla", helper -> vanilla(codex(helper)));
        add("find_broken_mob_and_mod_names", helper -> brokenMob(codex(helper)));
        add("strength_ranges_and_no_attack", TestList::ranges);
        add("strength_source", TestList::source);
        add("strength_source_with_an_error", TestList::brokenSource);
        add("strength_more_health_for_bosses_in_groups", TestList::bossHealth);
        add("strength_difficulty", TestList::difficulty);
        add("strength_nothing_enters_the_world", RealMobs::nothingLeftBehind);
        add("strength_like_real_mobs", RealMobs::compare);
        add("network_packets_survive_the_wire", TestList::wire);
        add("network_refuses_wrong_requests", TestList::refuses);
        add("network_limit", helper -> limit());
        add("client_store", TestList::clientStore);
        PlaceTests.register();
        ProgressTests.register();
        LearnTests.register();
        ScreenTests.register();
        DropTests.register();
        MobTests.register();
        RuleTests.register();
        EquipmentTests.register();
        CompatTests.register();
        LootTests.register();
        ScanTests.register();
        JourneyscopeTests.register();
        QuestTests.register();
        return TESTS;
    }

    static Codex codex(GameTestHelper helper) {
        return server(helper).codex();
    }

    static CodexServer server(GameTestHelper helper) {
        return CodexServer.of(helper.getLevel().getServer());
    }

    static ResourceLocation id(String id) {
        return id.contains(":") ? ResourceLocation.parse(id) : ResourceLocation.fromNamespaceAndPath(TestMod.ID, id);
    }

    static CodexMob mob(Codex codex, String id) {
        return codex.get(BuiltInRegistries.ENTITY_TYPE.get(id(id))).orElseThrow(() -> new IllegalStateException(id + " is not in the codex"));
    }

    static Strength strength(GameTestHelper helper, String id) {
        return server(helper).strength(mob(codex(helper), id), helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null).orElseThrow();
    }

    // ------------------------------------------------------------ files

    private static Map<ResourceLocation, EntryFiles.Merged> read(String... files) {
        List<EntryFiles.Source> sources = new ArrayList<>();
        for (String file : files) sources.add(new EntryFiles.Source(id("file_" + sources.size()), "test", file));
        return EntryFiles.merge(sources);
    }

    private static void everyField() {
        MobEntry entry = read("""
                {
                  "entity": "minecraft:blaze", "dimension": "minecraft:the_nether", "tier": 6, "attack": "melee", "hidden": false,
                  "location": { "type": "structure", "id": "minecraft:fortress" },
                  "locations": [{ "type": "structure", "id": "minecraft:fortress", "dimension": "minecraft:the_nether" }, { "type": "summoned" }, { "type": "natural" }, { "type": "biome", "id": "minecraft:plains" }],
                  "more_locations": [{ "type": "structure", "id": "minecraft:stronghold" }],
                  "base_attributes": { "max_health": 450, "minecraft:generic.armor": 2, "attack_damage": { "min": 12, "max": 14 }, "some_mod:power": 3 },
                  "by_difficulty": { "hard": { "max_health": 1.5 } }, "hits": [{ "whole": true }, { "attack_damage": 4, "times": { "min": 0.5, "max": 1.5 }, "plus": { "min": 0, "max": -1 } }],
                  "loot_tables": ["minecraft:chests/simple_dungeon"], "only_own_loot": true, "scripted_loot": true, "late_loot": true,
                  "extra_drops": [{ "item": "minecraft:nether_star", "chance": 0.5, "count": 2, "note": "note", "equipment": "sometimes" }, { "item": "minecraft:dragon_egg" }],
                  "quests": ["44CE8B132B901F07"], "model": { "scale": 1.5, "offset": [1, -2], "rotation": 90 }, "accepted": ["no_treasure_pool"]
                }""").get(id("minecraft:blaze")).entry();
        equal(entry.tier().orElse(0), 6, "tier");
        equal(entry.byDifficulty(), Map.of(Difficulty.HARD, Map.of(id("minecraft:generic.max_health"), 1.5)), "by difficulty");
        equal(entry.hits().orElseThrow(), List.of(new MobEntry.Hit(Optional.empty(), Range.of(1), Range.of(0), true), new MobEntry.Hit(Optional.of(4.0), new Range(0.5, 1.5), new Range(0, -1), false)), "hits");
        equal(entry.locations().orElseThrow().size(), 4, "locations");
        equal(entry.morePlaces(), List.of(new MobEntry.Place(MobEntry.Place.Kind.STRUCTURE, Optional.of(id("minecraft:stronghold")), Optional.of(id("minecraft:the_nether")))), "more locations, in the dimension of the entry");
        equal(entry.baseAttributes().get(id("minecraft:generic.max_health")), Range.of(450), "short attribute name");
        equal(entry.baseAttributes().get(id("minecraft:generic.attack_damage")), new Range(12, 14), "range");
        that(entry.baseAttributes().containsKey(id("some_mod:power")), "attribute of a missing mod is kept");
        equal(entry.extraDrops().get(0), new MobEntry.ExtraDrop(id("minecraft:nether_star"), 0.5F, Range.of(2), Optional.of("note"), Optional.of(MobEntry.ExtraDrop.Equipped.SOMETIMES)), "extra drop");
        equal(entry.extraDrops().get(1), new MobEntry.ExtraDrop(id("minecraft:dragon_egg"), 1, Range.of(1), Optional.empty(), Optional.empty()), "extra drop with the usual values");
        equal(entry.model().orElseThrow(), new MobEntry.Model(1.5F, List.of(1F, -2F), 90), "model");
        equal(entry.quests().orElseThrow(), List.of("44CE8B132B901F07"), "quests");
        equal(entry.accepted().orElseThrow(), List.of("no_treasure_pool"), "accepted");
        equal(entry.lootTables(), List.of(id("minecraft:chests/simple_dungeon")), "loot tables");
        that(entry.onlyOwnLoot() && entry.scriptedLoot() && entry.lateLoot(), "only its own loot and what a script gives, and late");
        that(!read("{\"entity\": \"minecraft:blaze\"}").get(id("minecraft:blaze")).entry().onlyOwnLoot(), "without the field it is a usual mob");
    }

    private static void modNames() {
        Map<String, String> names = Map.of("L_Ender's Cataclysm 1.21.1", "L_Ender's Cataclysm", "Some Mod v2.3.0-beta", "Some Mod", "Some Mod [NeoForge]", "Some Mod", "Some Mod (Forge) 1.0", "Some Mod", "Portal 2", "Portal 2", "Farmer's Delight", "Farmer's Delight", "1.21.1", "1.21.1",
                "Alex's Mobs", "Alex's Mobs", "Some-Mod-1.21.1-3.33", "Some-Mod");
        names.forEach((name, should) -> equal(Names.withoutVersion(name), should, "name of a mod"));
    }

    private static void brokenFiles() {
        List<String> broken = List.of("", "{", "[]", "5", "{}", "{\"entity\": 3}", "{\"entity\": \"Not An Id\"}", "{\"entity\": \"minecraft:cow\", \"tier\": 7}",
                "{\"entity\": \"minecraft:cow\", \"tier\": \"high\"}", "{\"entity\": \"minecraft:cow\", \"attack\": \"bite\"}", "{\"entity\": \"minecraft:cow\", \"attack\": []}", "{\"entity\": \"minecraft:cow\", \"location\": {\"type\": \"structure\"}}",
                "{\"entity\": \"minecraft:cow\", \"base_attributes\": {\"max_helth\": 5}}", "{\"entity\": \"minecraft:cow\", \"base_attributes\": {\"max_health\": {\"min\": 9, \"max\": 3}}}",
                "{\"entity\": \"minecraft:cow\", \"base_attributes\": {\"max_health\": -1}}", "{\"entity\": \"minecraft:cow\", \"extra_drops\": [{\"item\": \"minecraft:stone\", \"chance\": 2}]}",
                "{\"entity\": \"minecraft:cow\", \"model\": {\"offset\": [1]}}", "{\"entity\": \"minecraft:cow\", \"hidden\": \"yes\"}", "{\"entity\": \"minecraft:wardenn\"}");
        for (String file : broken) equal(read(file).size(), 0, "broken file is ignored: " + file);
        List<String> all = new ArrayList<>(broken);
        all.add(3, "{\"entity\": \"minecraft:pig\", \"tier\": 1}");
        all.add("{\"entity\": \"missing_mod:boss\", \"tier\": 1}");
        all.add("{\"entity\": \"minecraft:sheep\", \"tier\": 2, \"a_typo\": 1}");
        equal(read(all.toArray(String[]::new)).keySet(), java.util.Set.of(id("minecraft:pig"), id("minecraft:sheep")), "good files beside broken ones");
    }

    private static void severalFiles(GameTestHelper helper) {
        EntryFiles.Merged merged = read("{\"entity\": \"minecraft:cow\", \"tier\": 1, \"attack\": \"magic\", \"base_attributes\": {\"armor\": 1, \"max_health\": 5}, \"location\": {\"type\": \"natural\"}}",
                "{\"entity\": \"minecraft:cow\", \"tier\": 4, \"base_attributes\": {\"max_health\": 50}, \"locations\": [{\"type\": \"summoned\"}]}").get(id("minecraft:cow"));
        equal(merged.files(), List.of(id("file_0"), id("file_1")), "both files are named");
        equal(merged.entry().tier().orElse(0), 4, "later tier");
        equal(merged.entry().attack().orElseThrow(), List.of(AttackKind.MAGIC), "attack stays");
        MobEntry hits = read("{\"entity\": \"minecraft:cow\", \"hits\": [{\"plus\": 2}]}", "{\"entity\": \"minecraft:cow\", \"tier\": 1}").get(id("minecraft:cow")).entry();
        that(hits.hits().isPresent(), "hits stay");
        that(read("{\"entity\": \"minecraft:cow\", \"hits\": [{\"plus\": 2}]}", "{\"entity\": \"minecraft:cow\", \"base_attributes\": {\"attack_damage\": 5}}").get(id("minecraft:cow")).entry().hits().isEmpty(), "a later number for the attack damage means just this number");
        equal(merged.entry().baseAttributes(), Map.of(id("minecraft:generic.armor"), Range.of(1), id("minecraft:generic.max_health"), Range.of(50)), "attributes one by one");
        that(merged.entry().location().isEmpty() && merged.entry().locations().isPresent(), "later place replaces the old one");
        // The file of Lexiscope itself comes first, the one of another mod or data pack adds to it.
        EntryFiles.Merged panda = EntryFiles.of(id("minecraft:panda")).orElseThrow();
        equal(panda.files(), List.of(id("lexiscope:minecraft/panda"), id("panda")), "own file first");
        equal(panda.entry().baseAttributes(), Map.of(id("minecraft:generic.max_health"), new Range(10, 20), id("minecraft:generic.armor"), Range.of(0)), "values of both files");
        equal(helper.getLevel().getServer().getResourceManager().getResource(id("lexiscope:lexiscope/entries/minecraft/panda.json")).orElseThrow().sourcePackId(), "mod/lexiscope", "the name EntryFiles looks for");
    }

    /** One file as it was in Boss Checklist Additions, and all of a folder with -Plexiscope.files. */
    private static void oldFiles() {
        String ossukage = "{ \"entity\": \"remnants:ossukage\", \"dimension\": \"minecraft:overworld\", \"location\": { \"type\": \"summoned\" }, \"tier\": 4,"
                + " \"base_attributes\": { \"max_health\": 800, \"armor\": 6, \"attack_damage\": 7 } }";
        MobEntry entry = MobEntry.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(ossukage)).getOrThrow();
        equal(entry.tier().orElse(0), 4, "tier");
        equal(entry.location().orElseThrow().type(), MobEntry.Place.Kind.SUMMONED, "location");
        equal(entry.baseAttributes().get(id("minecraft:generic.max_health")), Range.of(800), "health");
        equal(read(ossukage.replace("remnants:", "not_there:")).size(), 0, "file for a missing mod is skipped");
        String folder = System.getProperty("lexiscope.files");
        if (folder == null) return;
        try (Stream<Path> files = Files.walk(Path.of(folder))) {
            List<Path> bosses = files.filter(file -> file.toString().replace('\\', '/').matches(".*/boss_checklist_additions/bosses/.*\\.json")).toList();
            for (Path file : bosses) MobEntry.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(file))).getOrThrow(error -> new IllegalStateException(file + ": " + error));
            TestMod.LOG.info("read {} boss files from {}", bosses.size(), folder);
            that(!bosses.isEmpty(), "there are boss files in " + folder);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------ finding

    private static void tagBeforeFile(Codex codex) {
        CodexMob tagged = mob(codex, "tagged");
        equal(tagged.tier(), 3, "the tag says 3, the file 5");
        equal(tagged.foundBy(), FoundBy.TIER_TAG, "found by");
        that(tagged.miniboss(), "miniboss");
        CodexMob filed = mob(codex, "filed");
        equal(filed.tier(), 2, "tier from the file, the broken files beside it change nothing");
        equal(filed.foundBy(), FoundBy.FILE, "found by");
        equal(mob(codex, "only_mini").foundBy(), FoundBy.MINIBOSS_TAG, "a miniboss without a tier is a boss");
        equal(mob(codex, "refused").foundBy(), FoundBy.NOT_BOSS_TAG, "not_boss wins against boss");
        equal(mob(codex, "minecraft:panda").foundBy(), FoundBy.NOT_BOSS_TAG, "not_boss wins against a tier in the file");
        equal(mob(codex, "minecraft:panda").tier(), 0, "no tier then");
        that(!mob(codex, "refused").isBoss(), "not a boss");
        equal(mob(codex, "plain").foundBy(), FoundBy.NOTHING, "normal mob");
    }

    private static void bossBars(Codex codex) {
        for (String one : List.of("d", "e")) equal(mob(codex, "five_" + one).foundBy(), FoundBy.BOSS_BAR, "five kinds share the class: five_" + one);
        for (String one : List.of("a", "b", "c", "d", "e", "f")) equal(mob(codex, "six_" + one).foundBy(), FoundBy.NOTHING, "six kinds share the class: six_" + one);
        equal(mob(codex, "five_a").foundBy(), FoundBy.NOT_BOSS_TAG, "not_boss wins against the boss bar");
        for (String one : List.of("five_b", "five_c")) {
            that(codex.get(BuiltInRegistries.ENTITY_TYPE.get(id(one))).isEmpty(), one + " is hidden");
            that(codex.isHidden(BuiltInRegistries.ENTITY_TYPE.get(id(one))), one + " is known as hidden");
        }
    }

    private static void vanilla(Codex codex) {
        List<CodexMob> mobs = codex.mobs().stream().filter(mob -> mob.id().getNamespace().equals("minecraft")).toList();
        equal(mobs.stream().filter(CodexMob::isBoss).map(mob -> mob.id().getPath()).toList(), List.of("elder_guardian", "ender_dragon", "warden", "wither"), "bosses");
        equal(mobs.size(), 80, "82 mobs without giant and illusioner");
        that(mobs.stream().allMatch(mob -> mob.modName().equals("Minecraft")), "mod name");
        for (String one : List.of("zombie", "slime", "ghast", "shulker", "hoglin", "phantom", "guardian", "drowned")) equal(mob(codex, "minecraft:" + one).kind(), MobKind.HOSTILE, one);
        for (String one : List.of("cod", "squid", "glow_squid", "dolphin", "axolotl", "tadpole", "pufferfish")) equal(mob(codex, "minecraft:" + one).kind(), MobKind.WATER, one);
        for (String one : List.of("cow", "turtle", "frog", "villager", "iron_golem", "bat", "wolf")) equal(mob(codex, "minecraft:" + one).kind(), MobKind.ANIMALS, one);
    }

    private static void brokenMob(Codex codex) {
        that(codex.get(BuiltInRegistries.ENTITY_TYPE.get(id("broken"))).isEmpty(), "the mob with an error is left out");
        equal(mob(codex, "plain").modName(), "Lexiscope Tests", "mod name");
        equal(mob(codex, TestMod.OTHER_NAMESPACE + ":stranger").modName(), "Lexiscope Tests", "mod name behind another namespace");
    }

    // ------------------------------------------------------------ strength

    private static void ranges(GameTestHelper helper) {
        Strength slime = strength(helper, "minecraft:slime");
        equal(slime.health(), new Range(1, 16), "slime health");
        equal(slime.attack().orElseThrow(), new Range(0, 4), "slime attack");
        equal(slime.attackKinds(), List.of(AttackKind.MELEE), "slime attack kind");
        equal(strength(helper, "minecraft:magma_cube").armor(), new Range(3, 12), "magma cube armor");
        equal(strength(helper, "minecraft:ender_dragon").attack().orElseThrow(), new Range(5, 10), "dragon without the attribute");
        equal(strength(helper, "minecraft:guardian").attackKinds(), List.of(AttackKind.MAGIC), "guardian");
        equal(strength(helper, "minecraft:guardian").attack().orElseThrow(), Range.of(6), "guardian beam");
        Map<String, AttackKind> without = Map.of("wither", AttackKind.RANGED, "creeper", AttackKind.EXPLOSION, "witch", AttackKind.MAGIC, "skeleton", AttackKind.RANGED, "pillager", AttackKind.RANGED,
                "cow", AttackKind.NONE, "allay", AttackKind.NONE, "rabbit", AttackKind.NONE, "snow_golem", AttackKind.RANGED);
        without.forEach((name, kind) -> {
            equal(strength(helper, "minecraft:" + name).attackKinds(), List.of(kind), name);
            that(strength(helper, "minecraft:" + name).attack().isEmpty(), name + " has no attack value");
        });
        // Close combat and something else: the number is the one up close
        Map.of("blaze", 6, "warden", 30).forEach((name, attack) -> {
            equal(strength(helper, "minecraft:" + name).attackKinds(), List.of(AttackKind.MELEE, AttackKind.RANGED), name);
            equal(strength(helper, "minecraft:" + name).attack().orElseThrow(), Range.of(attack), name + " up close");
        });
        for (String name : List.of("drowned", "piglin")) equal(strength(helper, "minecraft:" + name).attackKinds(), List.of(AttackKind.MELEE, AttackKind.RANGED), name + " without a file");
        for (String name : List.of("spider", "bee", "fox", "endermite", "axolotl", "goat", "phantom")) equal(strength(helper, "minecraft:" + name).attack().orElseThrow(), Range.of(2), "a real 2: " + name);
    }

    /** Plays a difficulty mod: levels 10 to 20, every level is 10 percent more health and attack. */
    private static class Levels implements StrengthSource {
        @Override
        public String name() {
            return "Test Levels";
        }

        @Override
        public Optional<Range> levels(Mob mob, Spot spot, @Nullable ServerPlayer player) {
            return Optional.of(new Range(10, 20));
        }

        @Override
        public List<Bonus> bonuses(Mob mob, Situation now) {
            that(mob.blockPosition().equals(now.spot().place()), "the mob is at the place");
            return List.of(new Bonus("level", Component.literal("Level 10-20"), Component.literal("Level"), false, one -> more(one, "level", now.level() * 0.1)),
                    new Bonus("nothing", Component.literal("Nothing"), Component.literal("Nothing"), false, one -> {}));
        }

        private static void more(Mob mob, String name, double share) {
            for (var attribute : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
                if (mob.getAttributes().hasAttribute(attribute)) mob.getAttribute(attribute).addOrUpdateTransientModifier(new AttributeModifier(id(name), share, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            }
        }

        @Override
        public Optional<Crowd> crowd(Mob mob, Situation now) {
            return Optional.of(new Crowd(1, 5, one -> more(one, "players", 0.25)));
        }
    }

    private static void source(GameTestHelper helper) {
        StrengthSource levels = new Levels();
        StrengthSources.add(levels);
        try {
            Strength zombie = strength(helper, "minecraft:zombie");
            equal(zombie.level().orElseThrow(), new Range(10, 20), "level");
            equal(zombie.health(), new Range(40, 60), "20 health at level 10 and 20");
            equal(zombie.attack().orElseThrow(), new Range(6, 24), "3 at level 10 to 8 at level 20");
            equal(zombie.sources(), List.of("Test Levels"), "sources");
            equal(zombie.parts().stream().map(part -> part.name().getString() + " " + part.health() + " " + part.attack()).toList(), List.of("Base 20 3 - 8", "Level 10-20 20 - 40 3 - 16"), "where the values come from, without what adds nothing");
            equal(zombie.perPlayer().orElseThrow(), new Strength.PerPlayer(1, Range.of(5), 2 / 24.0, 5), "a quarter of the own values");
            Strength golem = strength(helper, "minecraft:iron_golem");
            equal(golem.attack().orElseThrow(), new Range(15, 66.5), "half of 30 to one and a half of 45 minus 1");
            equal(strength(helper, "minecraft:slime").attack().orElseThrow(), new Range(0, 12), "small slimes never hurt");
            equal(strength(helper, "minecraft:magma_cube").attack().orElseThrow(), new Range(4, 14), "the 2 on top are fixed in the code");
            equal(strength(helper, "minecraft:ender_dragon").attack().orElseThrow(), new Range(5, 10), "no bonus on damage that is fixed in the code");
            equal(strength(helper, "minecraft:ender_dragon").health(), new Range(400, 600), "but on its health");
            equal(strength(helper, "minecraft:pufferfish").attack().orElseThrow(), new Range(2, 3), "the spikes too");
        } finally {
            StrengthSources.remove(levels);
        }
        equal(strength(helper, "minecraft:zombie").health(), Range.of(20), "without the source");
    }

    /** Bosses get 50 percent more for every further one of up to 3 players. */
    private static void bossHealth(GameTestHelper helper) {
        RuleFiles.Loaded rules = RuleFiles.read(Map.of(id("rules"), "{\"boss_health\": {\"per_player\": 0.5, \"most_players\": 3, \"modifier\": \"my_pack:group\"}}"), List.of());
        equal(rules.broken(), List.of(), "the file");
        RuleFiles.BossHealth rule = rules.files().getFirst().content().bossHealth().orElseThrow();
        equal(rule, new RuleFiles.BossHealth(0.5, 3, Optional.of(id("my_pack:group"))), "the rule");
        equal(RuleFiles.read(Map.of(id("rules"), "{\"boss_health\": {\"per_player\": 0.5}}"), List.of()).broken().size(), 1, "without the number of players");
        equal(RuleFiles.bossHealth(), Optional.empty(), "nothing without a file");
        List<Bot> bots = new ArrayList<>();
        try (AutoCloseable before = RuleFiles.during(rules)) {
            List<Double> healths = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                bots.add(new Bot(helper.getLevel(), "LexiGroup" + i, helper.absolutePos(BlockPos.ZERO).getCenter()));
                healths.add(strength(helper, "minecraft:warden").health().max());
            }
            equal(healths, List.of(500.0, 750.0, 1000.0, 1000.0), "a warden with one to four players");
            equal(strength(helper, "minecraft:warden").perPlayer().orElseThrow(), new Strength.PerPlayer(4, Range.of(0), 0, 3), "full");
            equal(strength(helper, "minecraft:zombie").health(), Range.of(20), "only bosses");
            that(StrengthSources.isKnown(id("my_pack:group")), "recognized on a real boss, so it is not learned");
        } catch (Exception e) {
            throw e instanceof RuntimeException own ? own : new IllegalStateException(e);
        } finally {
            bots.forEach(Bot::close);
        }
    }

    private static void brokenSource(GameTestHelper helper) {
        int[] calls = new int[1];
        StrengthSource broken = new Levels() {
            @Override
            public List<Bonus> bonuses(Mob mob, Situation now) {
                calls[0]++;
                throw new NoSuchMethodError("thrown on purpose by the test");
            }
        };
        StrengthSources.add(broken);
        equal(strength(helper, "minecraft:cow").health(), Range.of(10), "the cow still has values");
        strength(helper, "minecraft:cow");
        equal(calls[0], 1, "switched off after the first error");
    }

    private static void difficulty(GameTestHelper helper) {
        Strength spider = strength(helper, "minecraft:zombified_piglin");
        equal(spider.attackOnPlayers(Difficulty.EASY).orElseThrow(), Range.of(5), "easy");
        equal(spider.attackOnPlayers(Difficulty.NORMAL).orElseThrow(), Range.of(8), "normal");
        equal(spider.attackOnPlayers(Difficulty.HARD).orElseThrow(), Range.of(12), "hard");
        equal(strength(helper, "minecraft:spider").attackOnPlayers(Difficulty.EASY).orElseThrow(), Range.of(2), "small damage is not raised on easy");
    }

    // ------------------------------------------------------------ network

    static <T> T overTheWire(GameTestHelper helper, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T packet, int most) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        codec.encode(buffer, packet);
        int size = buffer.readableBytes();
        T result = codec.decode(buffer);
        equal(buffer.readableBytes(), 0, "everything is read");
        that(size <= most, packet.getClass().getSimpleName() + " has " + size + " bytes, more than " + most);
        return result;
    }

    private static void wire(GameTestHelper helper) {
        CodexList list = server(helper).list();
        KillCounts kills = new KillCounts(Map.of(1, 2, 3, 0));
        equal(overTheWire(helper, KillCounts.STREAM_CODEC, kills, 10), kills, "kills");
        equal(overTheWire(helper, CodexList.STREAM_CODEC, list, 6 * list.lines().size() + 500), list, "list");
        for (CodexMob mob : codex(helper).entries()) {
            MobRequest request = new MobRequest(mob.key(), true);
            equal(overTheWire(helper, MobRequest.STREAM_CODEC, request, 6), request, "request");
            MobDetails details = server(helper).answer(FakePlayerFactory.getMinecraft(helper.getLevel()), request).orElseThrow();
            equal(overTheWire(helper, MobDetails.STREAM_CODEC, details, 1000), details, "details of " + mob.id());
        }
    }

    private static void refuses(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        for (int wrong : new int[] {-1, Integer.MIN_VALUE, Integer.MAX_VALUE, 1_000_000}) that(server(helper).answer(player, new MobRequest(wrong, false)).isEmpty(), "unknown number " + wrong);
        for (String one : List.of("minecraft:player", "minecraft:armor_stand", "minecraft:arrow", "minecraft:giant", "broken", "five_b"))
            that(server(helper).answer(player, request(BuiltInRegistries.ENTITY_TYPE.get(id(one)))).isEmpty(), "not in the list: " + one);
        that(server(helper).answer(player, request(EntityType.COW)).isPresent(), "a cow is fine");
    }

    private static MobRequest request(EntityType<?> type) {
        return new MobRequest(EntryKey.of(type), false);
    }

    private static void limit() {
        RequestLimit limit = new RequestLimit();
        UUID one = UUID.randomUUID(), other = UUID.randomUUID();
        int allowed = 0;
        for (int i = 0; i < 1000; i++) if (limit.allows(one, 100)) allowed++;
        equal(allowed, 20, "at once");
        that(limit.allows(other, 100), "another player is not slowed down");
        allowed = 0;
        for (int tick = 101; tick <= 200; tick++) for (int i = 0; i < 50; i++) if (limit.allows(one, tick)) allowed++;
        equal(allowed, 50, "within the next 5 seconds");
        allowed = 0;
        for (int i = 0; i < 1000; i++) if (limit.allows(one, 10_000)) allowed++;
        equal(allowed, 20, "after a long break");
    }

    private static void clientStore(GameTestHelper helper) {
        List<Object> sent = new ArrayList<>();
        try {
            ClientCodex.joined(null);
            equal(ClientCodex.state(), ClientCodex.State.NOT_ON_SERVER, "server without Lexiscope");
            ClientCodex.ask(EntryKey.of(EntityType.COW), false);
            ClientCodex.joined(sent::add);
            equal(ClientCodex.state(), ClientCodex.State.WAITING, "before the list");
            ClientCodex.receive(server(helper).list());
            equal(ClientCodex.state(), ClientCodex.State.READY, "with the list");
            ClientCodex.ask(EntryKey.of(EntityType.COW), false);
            ClientCodex.ask(EntryKey.of(EntityType.COW), false);
            equal(sent, List.of(request(EntityType.COW)), "asks once, and never a server without Lexiscope");
            ClientCodex.receive(new KillCounts(Map.of(BuiltInRegistries.ENTITY_TYPE.getId(EntityType.COW), 7, 1_000_000, 3)));
            equal(ClientCodex.kills(EntryKey.of(EntityType.COW)), 7, "kills");
            ClientCodex.receive(new KillCounts(Map.of(EntryKey.group(0), 4)));
            equal(ClientCodex.kills(EntryKey.group(0)), 4, "kills of a special entry");
            ClientCodex.receive(server(helper).answer(FakePlayerFactory.getMinecraft(helper.getLevel()), request(EntityType.COW)).orElseThrow());
            equal(ClientCodex.details(EntryKey.of(EntityType.COW)).orElseThrow().strength().orElseThrow().health(), Range.of(10), "details");
            ClientCodex.receive(server(helper).list());
            that(ClientCodex.details(EntryKey.of(EntityType.COW)).isEmpty(), "a new list throws the old details away");
            equal(ClientCodex.kills(EntryKey.group(0)), 0, "after /reload this number can belong to another special entry");
        } finally {
            ClientCodex.left();
        }
        equal(ClientCodex.state(), ClientCodex.State.OFFLINE, "after leaving");
        that(ClientCodex.lines().isEmpty(), "empty after leaving");
        equal(ClientCodex.kills(EntryKey.of(EntityType.COW)), 0, "no kills after leaving");
    }
}
