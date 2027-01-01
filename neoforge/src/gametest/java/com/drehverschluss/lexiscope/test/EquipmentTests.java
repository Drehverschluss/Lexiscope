package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.client.DropGroups;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.drops.DropBook;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.Drops.Worn;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.drops.Why;
import com.drehverschluss.lexiscope.network.MobDrops;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;

/** What mobs wear, hold and give by code, and all their drops against mobs that really appear and really die. */
final class EquipmentTests {
    /** {@code -Plexiscope.kills=20000} for a closer look. */
    private static final int KILLS = Integer.getInteger("lexiscope.kills", 2000);

    private EquipmentTests() {}

    static void register() {
        TestList.add("equipment_read_from_the_mob", EquipmentTests::read);
        TestList.add("equipment_like_real_kills", EquipmentTests::likeRealKills);
        TestList.add("equipment_heads_by_a_charged_creeper", EquipmentTests::heads);
    }

    private static Drops drops(GameTestHelper helper, String mob) {
        DropBook book = TestList.server(helper).drops();
        book.finish();
        return book.of(TestList.mob(TestList.codex(helper), "minecraft:" + mob)).orElseThrow();
    }

    private static Drops.Line line(Drops drops, Item item) {
        return drops.lines().stream().filter(line -> line.item().is(item)).findFirst().orElseThrow(() -> new IllegalStateException("no " + item + " in " + drops.lines()));
    }

    /** The lines a reader sees, those with several items with their number. */
    private static List<Integer> groups(Drops drops) {
        List<MobDrops.Line> lines = MobDrops.of(0, false, drops, Steps.EVERYTHING, Optional.empty(), Optional.empty()).getFirst().lines();
        return DropGroups.of(lines, IntStream.range(0, lines.size()).boxed().toList()).stream().map(List::size).toList();
    }

    private static void read(GameTestHelper helper) {
        for (var one : Map.of("skeleton", Items.BOW, "stray", Items.BOW, "bogged", Items.BOW, "wither_skeleton", Items.STONE_SWORD, "zombified_piglin", Items.GOLDEN_SWORD, "vindicator", Items.IRON_AXE,
                "pillager", Items.CROSSBOW, "piglin_brute", Items.GOLDEN_AXE).entrySet()) {
            Drops.Line line = line(drops(helper, one.getKey()), one.getValue());
            equal(line.worn(), Worn.ALWAYS, one.getKey());
            that(Math.abs(line.chance().orElse(0.0) - 0.085) < 1e-6, one.getKey() + " " + line);
        }
        Drops zombie = drops(helper, "zombie"), skeleton = drops(helper, "skeleton"), pillager = drops(helper, "pillager");
        for (Drops drops : List.of(zombie, skeleton)) {
            List<Drops.Line> armor = drops.lines().stream().filter(line -> line.worn() == Worn.ARMOR).toList();
            equal(armor.size(), 20, "five kinds of armor in four places " + armor);
            that(armor.stream().allMatch(line -> line.chance().isEmpty()), "how often depends on the place and the time");
        }
        equal(zombie.lines().stream().filter(line -> line.worn() == Worn.HELD).map(line -> line.item().getItem()).collect(Collectors.toSet()), Set.of(Items.IRON_SWORD, Items.IRON_SHOVEL), "held by some zombies");
        equal(groups(zombie).stream().filter(size -> size > 1).sorted().toList(), List.of(2, 20), "two lines for all of it");
        that(line(zombie, Items.ROTTEN_FLESH).worn() == Worn.NO && line(zombie, Items.ZOMBIE_HEAD).chance().isEmpty(), "the others are no equipment");
        that(drops(helper, "vex").lines().isEmpty(), "a vex keeps its sword");
        equal(line(pillager, Items.WHITE_BANNER).why().map(Why::kind), Optional.of(Why.Kind.CAPTAIN), "banner");
        equal(line(pillager, Items.OMINOUS_BOTTLE).why().map(Why::kind), Optional.of(Why.Kind.CAPTAIN), "bottle");
        equal(ScreenTexts.why(line(pillager, Items.OMINOUS_BOTTLE).why().orElseThrow()), "Only from a captain", "words for it");
        equal(pillager.uses().get(line(pillager, Items.CROSSBOW).use()).origin(), LootOrigin.EQUIPMENT, "origin");
        equal(groups(drops(helper, "fox")).stream().filter(size -> size > 1).toList(), List.of(3, 2), "what is equally likely in the mouth of a fox");
        for (CodexMob mob : TestList.codex(helper).mobs()) if (mob.id().getNamespace().equals("minecraft")) {
            int lines = groups(drops(helper, mob.id().getPath())).size();
            if (lines > 7) TestMod.LOG.info("Equipment: {} has {} lines", mob.id(), lines);
        }
        MobDrops packet = MobDrops.of(7, false, zombie, Steps.EVERYTHING, Optional.empty(), Optional.empty()).getFirst();
        equal(TestList.overTheWire(helper, MobDrops.STREAM_CODEC, packet, 10_000).lines().stream().map(MobDrops.Line::worn).toList(), zombie.lines().stream().map(Drops.Line::worn).toList(), "over the wire");
    }

    private static String key(ItemStack item) {
        return item.getItem() + " " + item.getHoverName().getString();
    }

    /** Lets mobs die and hears what they drop. Nothing of it stays in the world. */
    private static void watching(ServerLevel level, Set<String> out, Runnable action) {
        Consumer<LivingDropsEvent> drops = event -> {
            event.getDrops().forEach(one -> out.add(key(one.getItem())));
            event.setCanceled(true);
        };
        Consumer<LivingExperienceDropEvent> experience = event -> event.setCanceled(true);
        var before = new HashSet<>(ids(level));
        NeoForge.EVENT_BUS.addListener(LivingDropsEvent.class, drops);
        NeoForge.EVENT_BUS.addListener(LivingExperienceDropEvent.class, experience);
        try {
            action.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(drops);
            NeoForge.EVENT_BUS.unregister(experience);
            // Some bring a friend along, like the chicken of a small zombie.
            List<net.minecraft.world.entity.Entity> added = new ArrayList<>();
            level.getAllEntities().forEach(entity -> {
                if (entity != null && !before.contains(entity.getId())) added.add(entity);
            });
            added.forEach(net.minecraft.world.entity.Entity::discard);
        }
    }

    private static List<Integer> ids(ServerLevel level) {
        List<Integer> ids = new ArrayList<>();
        level.getAllEntities().forEach(entity -> {
            if (entity != null) ids.add(entity.getId());
        });
        return ids;
    }

    private static Mob appear(CodexMob entry, ServerLevel level, BlockPos place) {
        Mob mob = (Mob) entry.type().create(level);
        mob.moveTo(place, 0, 0);
        // As hard as it gets, so that there is armor.
        EventHooks.finalizeMobSpawn(mob, level, new DifficultyInstance(Difficulty.HARD, 2_000_000, 4_000_000, 1), MobSpawnType.NATURAL, null);
        return mob;
    }

    private static void likeRealKills(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos place = helper.absolutePos(new BlockPos(0, 1, 0));
        ServerPlayer player = FakePlayerFactory.getMinecraft(level);
        List<String> wrong = new ArrayList<>();
        int compared = 0, mobs = 0;
        double worst = 0;
        long start = System.nanoTime();
        for (CodexMob entry : TestList.codex(helper).mobs()) {
            // The egg is given by the fight and not by the dragon.
            if (!entry.id().getNamespace().equals("minecraft") || entry.type() == EntityType.ENDER_DRAGON) continue;
            mobs++;
            Drops drops = drops(helper, entry.id().getPath());
            Map<String, Integer> seen = new HashMap<>();
            Set<String> one = new HashSet<>();
            watching(level, one, () -> {
                for (int i = 0; i < KILLS; i++) {
                    Mob mob = appear(entry, level, place);
                    if (mob instanceof AgeableMob child) child.setAge(0); // young animals never drop anything
                    mob.tickCount = 100; // the game takes this number as the time since a player has hit it
                    mob.setLastHurtByPlayer(player);
                    mob.die(level.damageSources().playerAttack(player));
                    mob.discard();
                    one.forEach(key -> seen.merge(key, 1, Integer::sum));
                    one.clear();
                }
            });
            Map<String, Drops.Line> lines = new HashMap<>();
            drops.lines().forEach(line -> lines.put(key(line.item()), line));
            seen.forEach((key, times) -> {
                Drops.Line line = lines.get(key);
                if (line == null) wrong.add(entry.id() + " drops " + key + " " + times + " times, nobody knows about it");
                else if (line.why().filter(why -> why.kind() != Why.Kind.CAPTAIN).isPresent()) wrong.add(entry.id() + " drops " + key + " although it should not: " + line);
            });
            for (Drops.Line line : drops.lines()) {
                // How many sheep are black is up to the world.
                if (line.chance().isEmpty() || !line.variants().isEmpty()) continue;
                compared++;
                double p = line.chance().get(), often = seen.getOrDefault(key(line.item()), 0), off = Math.abs(often - p * KILLS), spread = Math.sqrt(p * (1 - p) * KILLS);
                if (spread > 0) worst = Math.max(worst, off / spread);
                if (KILLS > 2000) TestMod.LOG.info("REAL {} | {} | {} | calculated {}% | real {}% of {}", entry.id().getPath(), line.item().getItem(), line.worn(), String.format(Locale.ROOT, "%.3f", p * 100), String.format(Locale.ROOT, "%.3f", often * 100 / KILLS), KILLS);
                // Real mobs roll their own numbers, so this may never fail by chance.
                if (off > 5 * spread + 3) wrong.add(entry.id() + " " + key(line.item()) + ": calculated " + p + ", real " + often / KILLS);
            }
        }
        TestMod.LOG.info("Equipment: {} mobs died {} times each, {} chances compared, farthest off {} standard deviations, {} ms", mobs, KILLS, compared, String.format(Locale.ROOT, "%.1f", worst), (System.nanoTime() - start) / 1_000_000);
        that(wrong.isEmpty(), String.join("\n", wrong));
        that(compared >= 120 && mobs >= 79, "only " + compared + " chances of " + mobs + " mobs");
    }

    private static void heads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos place = helper.absolutePos(new BlockPos(0, 1, 0));
        Set<String> heads = new HashSet<>();
        for (CodexMob entry : TestList.codex(helper).mobs()) {
            if (!entry.id().getNamespace().equals("minecraft") || entry.type() == EntityType.ENDER_DRAGON) continue;
            Set<String> seen = new HashSet<>();
            watching(level, seen, () -> {
                Creeper creeper = EntityType.CREEPER.create(level);
                CompoundTag charged = new CompoundTag();
                charged.putBoolean("powered", true);
                creeper.readAdditionalSaveData(charged);
                DamageSource source = level.damageSources().explosion(creeper, creeper);
                Mob mob = appear(entry, level, place);
                mob.die(source);
                mob.discard();
            });
            Set<String> known = drops(helper, entry.id().getPath()).lines().stream().map(line -> key(line.item())).collect(Collectors.toSet());
            for (String key : seen) {
                that(known.contains(key), entry.id() + " gives " + key + " to a charged creeper, nobody knows about it");
                if (key.contains("head") || key.contains("skull")) heads.add(entry.id().getPath());
            }
        }
        equal(heads, Set.of("zombie", "skeleton", "creeper", "piglin", "wither_skeleton"), "mobs with a head");
    }
}
