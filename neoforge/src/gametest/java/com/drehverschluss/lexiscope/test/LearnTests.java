package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Bot.hit;
import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;
import static com.drehverschluss.lexiscope.test.TestList.id;
import static com.drehverschluss.lexiscope.test.TestList.server;

import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.FoundBy;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.learn.Adjustment;
import com.drehverschluss.lexiscope.learn.BossBarWatch;
import com.drehverschluss.lexiscope.learn.Encounters;
import com.drehverschluss.lexiscope.learn.WorldKnowledge;
import com.drehverschluss.lexiscope.places.Spot;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthCalculator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** What Lexiscope learns by watching. */
final class LearnTests {
    private LearnTests() {}

    static void register() {
        TestList.add("learn_values_in_a_real_fight", LearnTests::realFight);
        TestList.add("learn_values_rules", LearnTests::rules);
        TestList.add("learn_boss_by_its_bar", LearnTests::bossBar);
        TestList.add("learn_structure", LearnTests::structure);
        TestList.add("learn_file", LearnTests::file);
    }

    private static Vec3 place(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(0, 2, 0)).getCenter();
    }

    private static Mob mob(GameTestHelper helper, String type) {
        Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(id(type)).create(helper.getLevel());
        mob.moveTo(place(helper));
        mob.setNoAi(true);
        return mob;
    }

    private static void stronger(Mob mob, double factor) {
        mob.getAttribute(Attributes.MAX_HEALTH).addPermanentModifier(new AttributeModifier(id("stronger"), factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        mob.setHealth(mob.getMaxHealth());
    }

    /** Plays a mod nobody knows: the boss gets twice its health when it enters the world. */
    private static void realFight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceLocation type = id("five_e");
        CodexMob entry = TestList.mob(TestList.codex(helper), "five_e");
        Consumer<EntityJoinLevelEvent> unknownMod = event -> {
            if (event.getEntity() instanceof Mob mob && BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).equals(type)) stronger(mob, 2);
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, unknownMod);
        Mob boss = mob(helper, "five_e");
        try (Bot bot = new Bot(level, "LexiC", place(helper))) {
            equal(server(helper).strength(entry, level, BlockPos.ZERO, null).orElseThrow().health(), Range.of(20), "calculated");
            level.addFreshEntity(boss);
            hit(boss, level.damageSources().playerAttack(bot.player), 1);
            Strength learned = server(helper).strength(entry, level, BlockPos.ZERO, null).orElseThrow();
            equal(learned.health(), Range.of(40), "learned after the first hit");
            that(learned.adjusted(), "with the note");
        } finally {
            NeoForge.EVENT_BUS.unregister(unknownMod);
            boss.discard();
            server(helper).knowledge().adjust(type, Adjustment.NONE);
        }
        that(!server(helper).strength(entry, level, BlockPos.ZERO, null).orElseThrow().adjusted(), "clean again");
    }

    private static void rules(GameTestHelper helper) {
        WorldKnowledge knowledge = new WorldKnowledge();
        Encounters encounters = new Encounters(knowledge);
        Consumer<Mob> meet = mob -> encounters.compare(TestList.mob(TestList.codex(helper), BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString()), mob,
                TestList.strength(helper, BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString()));
        ResourceLocation boss = id("five_d"), cow = id("minecraft:cow"), slime = id("minecraft:slime"), zombie = id("minecraft:zombie");

        Mob enchanted = mob(helper, "five_d");
        enchanted.addEffect(new MobEffectInstance(MobEffects.HEALTH_BOOST, 1000, 4));
        enchanted.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        helper.getLevel().addFreshEntity(enchanted);
        enchanted.tick();
        that(enchanted.getMaxHealth() == 40 && enchanted.getArmorValue() == 8, "the effect and the armor work: " + enchanted.getMaxHealth() + ", " + enchanted.getArmorValue());
        enchanted.setHealth(3);
        meet.accept(enchanted);
        equal(knowledge.adjustment(boss), Adjustment.NONE, "effects, armor and lost health are not learned");
        enchanted.discard();

        Mob strong = mob(helper, "five_d");
        stronger(strong, 1.05);
        meet.accept(strong);
        equal(knowledge.adjustment(boss), Adjustment.NONE, "5 percent is not worth it");
        strong = mob(helper, "five_d");
        stronger(strong, 3);
        strong.getAttribute(Attributes.ARMOR).setBaseValue(7);
        meet.accept(strong);
        Strength shown = learned(helper, knowledge, "five_d");
        equal(shown.health() + ", " + shown.armor(), "60, 7", "a boss is learned at once, armor too where there was none");
        meet.accept(mob(helper, "five_d"));
        equal(knowledge.adjustment(boss), Adjustment.NONE, "the next one is normal again");

        for (int i = 0; i < 3; i++) {
            equal(knowledge.adjustment(cow), Adjustment.NONE, "a normal mob needs three that agree");
            Mob strongCow = mob(helper, "minecraft:cow");
            stronger(strongCow, 2);
            meet.accept(strongCow);
        }
        equal(learned(helper, knowledge, "minecraft:cow").health(), Range.of(20), "three strong cows");

        for (double factor : new double[] {2, 3, 4, 5, 2}) {
            Mob leader = mob(helper, "minecraft:zombie");
            stronger(leader, factor);
            meet.accept(leader);
        }
        equal(knowledge.adjustment(zombie), Adjustment.NONE, "leaders of zombies are all different");

        for (int size : new int[] {1, 2, 4, 1, 2, 4}) {
            Slime normal = (Slime) mob(helper, "minecraft:slime");
            normal.setSize(size, true);
            meet.accept(normal);
        }
        equal(knowledge.adjustment(slime), Adjustment.NONE, "within the range");
        for (int i = 0; i < 3; i++) {
            Slime strongSlime = (Slime) mob(helper, "minecraft:slime");
            strongSlime.setSize(4, true);
            stronger(strongSlime, 2);
            meet.accept(strongSlime);
        }
        equal(learned(helper, knowledge, "minecraft:slime").health(), new Range(2, 32), "outside of the range");

        knowledge.playedWith("first");
        that(!knowledge.adjustment(slime).equals(Adjustment.NONE), "known since the first start");
        knowledge.playedWith("first");
        that(!knowledge.adjustment(slime).equals(Adjustment.NONE), "the same mods");
        knowledge.playedWith("other mods");
        equal(knowledge.adjustment(slime), Adjustment.NONE, "learned again with other mods");

        // A world from before there were connections does not say how it has calculated.
        knowledge.adjust(boss, new Adjustment(new Adjustment.Change(2, 0), new Adjustment.Change(1, 0), new Adjustment.Change(1, 0), new Adjustment.Change(1, 0)));
        knowledge.learnBoss(id("six_a"));
        that(knowledge.calculatedWith("levels 1"), "something was forgotten");
        equal(knowledge.adjustment(boss), Adjustment.NONE, "learned again with a connection");
        equal(knowledge.bosses(), Set.of(id("six_a")), "what does not depend on it stays");
        that(!knowledge.calculatedWith("levels 1"), "the same again");
    }

    private static Strength learned(GameTestHelper helper, WorldKnowledge knowledge, String id) {
        CodexMob mob = TestList.mob(TestList.codex(helper), id);
        return StrengthCalculator.calculate(mob, List.of(Spot.at(helper.getLevel(), helper.absolutePos(BlockPos.ZERO))), null, knowledge.adjustment(mob.id())).orElseThrow();
    }

    private static void bossBar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Codex codex = TestList.codex(helper);
        ResourceLocation type = id("six_a");
        Mob mob = mob(helper, "six_a");
        level.addFreshEntity(mob);
        BossBarWatch.clear();
        try (Bot bot = new Bot(level, "LexiD", place(helper))) {
            ServerBossEvent bar = new ServerBossEvent(mob.getType().getDescription(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
            bar.addPlayer(bot.player);
            equal(BossBarWatch.look(codex), Set.of(), "a full bar says nothing");
            mob.setHealth(10);
            equal(BossBarWatch.look(codex), Set.of(), "the bar does not follow the health");
            bar.setProgress(0.5F);
            mob.setCustomName(net.minecraft.network.chat.Component.literal("six"));
            equal(BossBarWatch.look(codex), Set.of(), "a special one with a name");
            mob.setCustomName(null);
            equal(BossBarWatch.look(codex), Set.of(type), "the bar belongs to the mob");
            equal(BossBarWatch.look(codex), Set.of(), "only once");
            ServerBossEvent raid = new ServerBossEvent(net.minecraft.network.chat.Component.translatable("event.minecraft.raid"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
            raid.setProgress(0.5F);
            raid.addPlayer(bot.player);
            equal(BossBarWatch.look(codex), Set.of(), "a raid");
        } finally {
            mob.discard();
            BossBarWatch.clear();
        }
        Codex later = Codex.build(level, Set.of(type, id("refused"), id("five_b")));
        equal(TestList.mob(later, "six_a").foundBy(), FoundBy.FIGHT, "a boss from then on");
        equal(TestList.mob(later, "refused").foundBy(), FoundBy.NOT_BOSS_TAG, "not_boss wins");
        that(later.isHidden(BuiltInRegistries.ENTITY_TYPE.get(id("five_b"))), "hidden wins");
    }

    /** Puts a real outpost into the chunk of the test, as if the world had been generated with it. */
    private static void structure(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceLocation outpost = id("minecraft:pillager_outpost");
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(outpost);
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        StructureStart start = structure.generate(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState(),
                level.getStructureManager(), 1, chunk, 0, level, biome -> true);
        that(start.isValid(), "the outpost was generated");
        BlockPos inside = start.getPieces().getFirst().getBoundingBox().getCenter();
        Mob mob = mob(helper, "plain");
        mob.moveTo(inside, 0, 0);
        equal(Encounters.structureAt(mob), Optional.empty(), "nothing there yet");
        level.getChunk(chunk.x, chunk.z).setStartForStructure(structure, start);
        ChunkPos here = new ChunkPos(inside);
        level.getChunk(here.x, here.z).addReferenceForStructure(structure, chunk.toLong());
        equal(Encounters.structureAt(mob), Optional.of(new Place(Place.Kind.STRUCTURE, Optional.of(outpost), Optional.of(level.dimension().location()))), "the structure around the mob");
        mob.moveTo(inside.above(200), 0, 0);
        equal(Encounters.structureAt(mob), Optional.empty(), "far above it");
        level.getChunk(chunk.x, chunk.z).setAllStarts(java.util.Map.of());
        level.getChunk(here.x, here.z).setAllReferences(java.util.Map.of());
    }

    private static void file(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        WorldKnowledge knowledge = new WorldKnowledge();
        Place place = new Place(Place.Kind.STRUCTURE, Optional.of(id("tower")), Optional.of(id("minecraft:overworld")));
        knowledge.playedWith("abc");
        knowledge.learnPlace(id("five_d"), place);
        knowledge.learnBoss(id("six_a"));
        Adjustment adjustment = new Adjustment(new Adjustment.Change(2.5, 0), new Adjustment.Change(1, 7), new Adjustment.Change(1, 0), new Adjustment.Change(1, 0));
        knowledge.adjust(id("five_d"), adjustment);
        CompoundTag saved = knowledge.save(new CompoundTag(), registries);
        WorldKnowledge again = WorldKnowledge.load(saved);
        equal(again.places(), java.util.Map.of(id("five_d"), place), "places");
        equal(again.bosses(), Set.of(id("six_a")), "bosses");
        equal(again.adjustment(id("five_d")), adjustment, "adjustment");
        equal(again.save(new CompoundTag(), registries), saved, "saved again");
        CompoundTag broken = saved.copy();
        broken.getCompound("places").putString("x", "y");
        broken.getCompound("adjustments").putString("five", "z");
        equal(WorldKnowledge.load(broken).places().size(), 1, "broken entries only lose themselves");
    }
}
