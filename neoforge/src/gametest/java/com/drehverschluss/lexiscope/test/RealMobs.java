package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.DropBook;
import com.drehverschluss.lexiscope.strength.Strength;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Slime;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Compares what Lexiscope shows with mobs that really appear in the world. */
final class RealMobs {
    private static final int EACH = 60;
    /** They hurt others in another way than {@code doHurtTarget}: ramming, flying into somebody, spikes. The numbers are in the code of the game. */
    private static final Set<String> OTHER_WAY = Set.of("goat", "ender_dragon", "pufferfish");

    private RealMobs() {}

    static void nothingLeftBehind(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> joined = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> watch = event -> joined.add(event.getEntity().toString());
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, watch);
        Set<Entity> before = entities(level);
        int chunks = level.getChunkSource().getLoadedChunksCount();
        try {
            Codex codex = Codex.build(level, Set.of());
            DropBook drops = new DropBook(level.getServer(), codex);
            drops.finish();
            for (CodexMob mob : codex.mobs()) {
                TestList.server(helper).strength(mob, level, helper.absolutePos(BlockPos.ZERO), null);
                that(drops.of(mob).isPresent(), "no drops of " + mob.id());
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(watch);
        }
        equal(joined, List.of(), "mobs that entered the world");
        equal(entities(level), before, "entities in the world");
        equal(level.getChunkSource().getLoadedChunksCount(), chunks, "loaded chunks");
    }

    /** Every vanilla mob appears 60 times and hits an iron golem once. All numbers have to be within what Lexiscope shows, and a single number has to be exact. */
    static void compare(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos place = helper.absolutePos(new BlockPos(0, 1, 0));
        Set<Entity> before = entities(level);
        List<String> wrong = new ArrayList<>();
        int compared = 0, attacks = 0;
        try {
            for (CodexMob entry : TestList.codex(helper).mobs()) {
                if (!entry.id().getNamespace().equals("minecraft")) continue;
                Strength shown = TestList.server(helper).strength(entry, level, place, null).orElseThrow();
                if (shown.attack().isPresent() && shown.attackKinds().contains(AttackKind.NONE)) wrong.add(entry.id() + " has a damage but does not attack");
                boolean hits = shown.attackKinds().contains(AttackKind.MELEE) && !OTHER_WAY.contains(entry.id().getPath());
                Seen health = new Seen(), armor = new Seen(), toughness = new Seen(), attack = new Seen();
                for (int i = 0; i < EACH; i++) {
                    Mob mob = (Mob) entry.type().create(level);
                    mob.moveTo(place, 0, 0);
                    EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(place), MobSpawnType.NATURAL, null);
                    level.addFreshEntity(mob);
                    mob.tick(); // weapons and armor only count from the first tick on
                    mob.moveTo(place, 0, 0);
                    health.add(mob.getMaxHealth());
                    armor.add(mob.getAttributeValue(Attributes.ARMOR));
                    toughness.add(mob.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
                    if (hits) attack.add(hit(mob, level, place));
                    mob.discard();
                }
                compared++;
                check(entry, "health", health, Optional.of(shown.health()), wrong);
                check(entry, "armor", armor, Optional.of(shown.armor()), wrong);
                check(entry, "toughness", toughness, Optional.of(shown.toughness()), wrong);
                if (hits) {
                    attacks++;
                    check(entry, "attack", attack, shown.attack(), wrong);
                }
            }
        } finally {
            // Some bring a friend along, like the chicken of a small zombie.
            for (Entity entity : entities(level)) if (!before.contains(entity)) entity.discard();
        }
        TestMod.LOG.info("compared {} mobs with {} real ones each, {} of them also by a hit", compared, EACH, attacks);
        equal(wrong, List.of(), "values that don't fit");
        equal(entities(level), before, "entities in the world");
    }

    /** The real damage, without armor and difficulty. */
    private static double hit(Mob mob, ServerLevel level, BlockPos place) {
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        golem.moveTo(place, 0, 0);
        golem.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        golem.setHealth(1000);
        if (mob instanceof Slime) mob.push(golem);
        else mob.doHurtTarget(golem);
        double damage = 1000 - golem.getHealth();
        golem.discard();
        return damage;
    }

    private static void check(CodexMob mob, String what, Seen seen, Optional<Range> shown, List<String> wrong) {
        boolean fits = shown.isPresent() && seen.range.min() >= shown.get().min() - 0.01 && seen.range.max() <= shown.get().max() + 0.01;
        if (!fits) wrong.add(mob.id() + " " + what + ": real " + seen.range + ", shown " + shown.map(Range::toString).orElse("nothing"));
        else if (!shown.get().isFixed()) TestMod.LOG.info("{} {}: real {}, shown {}", mob.id(), what, seen.range, shown.get());
    }

    private static final class Seen {
        private Range range;

        private void add(double value) {
            range = range == null ? Range.of(value) : range.with(Range.of(value));
        }
    }

    private static Set<Entity> entities(ServerLevel level) {
        Set<Entity> all = new HashSet<>();
        level.getAllEntities().forEach(entity -> {
            if (entity != null) all.add(entity);
        });
        return all;
    }
}
