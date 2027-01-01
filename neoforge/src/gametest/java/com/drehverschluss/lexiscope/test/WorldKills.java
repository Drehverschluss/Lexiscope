package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.places.Spot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * Bosses that stand in the world and die there, with everything that takes time: their last animation, the chest some of them leave behind, and scripts that only look
 * for it later. Many at once, every one in a place of its own.
 */
final class WorldKills {
    private static final int WIDTH = 10, SPACE = 12, WAVES = Integer.getInteger("lexiscope.waves", 3), HEIGHT = 90;

    /** The ones that don't drop anything in the moment they die. Only looked at here. */
    static final Set<String> IN_TIME = Set.of("bosses_of_mass_destruction:gauntlet", "bosses_of_mass_destruction:obsidilith", "loot_n_explore:frost_monarch", "alexsmobs:void_worm", "minecraft:ender_dragon");
    private static final List<String> OTHERS = List.of("cataclysm:ignis", "cataclysm:ancient_remnant", "bosses_of_mass_destruction:lich", "remnants:ossukage", "loot_n_explore:general_monarchs_guard", "minecraft:wither", "mowziesmobs:frostmaw");

    private final GameTestHelper helper;
    private final ServerLevel level;
    private final CodexMob boss;
    private final Bot bot;
    private final BlockPos corner;
    private final List<Set<Item>> all = new ArrayList<>();
    private final Map<UUID, Integer> events = new HashMap<>();
    private List<Set<Item>> now = new ArrayList<>();
    private final Set<UUID> mobs = new HashSet<>();
    private int wave, ticks;
    private final Consumer<EntityJoinLevelEvent> joins = this::joins;
    private final Consumer<LivingDropsEvent> drops = event -> events.merge(event.getEntity().getUUID(), 1, Integer::sum);

    private WorldKills(GameTestHelper helper, CodexMob boss, int index) {
        this.helper = helper;
        this.boss = boss;
        level = helper.getLevel();
        corner = new BlockPos(3000, HEIGHT, 3000 + index * (WIDTH + 4) * SPACE);
        bot = new Bot(level, "LexiKill" + index, corner.offset(-20, 0, -20).getCenter());
        bot.player.setInvulnerable(true);
        bot.player.setNoGravity(true);
    }

    static void register() {
        List<String> bosses = new ArrayList<>(OTHERS);
        IN_TIME.stream().filter(id -> !id.endsWith("dragon")).sorted().forEach(bosses::add);
        for (int i = 0; i < bosses.size(); i++) {
            String id = bosses.get(i);
            int index = i;
            TestList.addLong("world_" + id.substring(id.indexOf(':') + 1), 600 * WAVES, helper -> {
                Optional<CodexMob> boss = TestList.codex(helper).get(TestList.id(id));
                if (boss.isEmpty()) helper.succeed();
                else new WorldKills(helper, boss.get(), index).start();
            });
        }
    }

    private void start() {
        // All of them die in the same ticks, where Loot Integrations would give everybody the same.
        if (net.neoforged.fml.ModList.get().isLoaded("lootintegrations")) LootTests.Integrations.all().clear();
        LootTests.prepare(bot, 1);
        chunks(true);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityJoinLevelEvent.class, joins);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDropsEvent.class, drops);
        helper.onEachTick(this::tick);
    }

    private void chunks(boolean isOn) {
        for (int x = corner.getX() - SPACE >> 4; x <= corner.getX() + WIDTH * SPACE >> 4; x++) for (int z = corner.getZ() - SPACE >> 4; z <= corner.getZ() + WIDTH * SPACE >> 4; z++) level.setChunkForced(x, z, isOn);
    }

    private BlockPos place(int index) {
        return corner.offset(index % WIDTH * SPACE, 0, index / WIDTH * SPACE);
    }

    private boolean isHere(Vec3 place) {
        return place.x > corner.getX() - SPACE && place.x < corner.getX() + WIDTH * SPACE && place.z > corner.getZ() - SPACE && place.z < corner.getZ() + WIDTH * SPACE;
    }

    private void joins(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel() != level || !isHere(entity.position()) || entity == bot.player || mobs.contains(entity.getUUID())) return;
        // What the explosion of the gauntlet breaks is no loot.
        boolean isRubble = entity instanceof ItemEntity item && (item.getItem().is(net.minecraft.world.item.Items.NETHERRACK) || item.getItem().is(net.minecraft.world.item.Items.ANCIENT_DEBRIS));
        if (!isRubble && entity instanceof ItemEntity item && !now.isEmpty()) {
            int x = Math.clamp(Math.round((entity.getX() - corner.getX()) / SPACE), 0, WIDTH - 1), z = Math.clamp(Math.round((entity.getZ() - corner.getZ()) / SPACE), 0, WIDTH - 1);
            now.get(z * WIDTH + x).add(item.getItem().getItem());
        }
        event.setCanceled(true);
    }

    private void tick() {
        int time = ticks++ % 500;
        if (time == 20) kill();
        if (time == 480) {
            collect();
            if (++wave == WAVES) done();
        }
    }

    private void kill() {
        now = new ArrayList<>();
        for (int i = 0; i < WIDTH * WIDTH; i++) {
            now.add(new HashSet<>());
            Mob mob = (Mob) boss.type().create(level);
            mobs.add(mob.getUUID());
            mob.moveTo(place(i).getX() + 0.5, HEIGHT, place(i).getZ() + 0.5, 0, 0);
            mob.setNoGravity(true);
            level.addFreshEntity(mob);
            mob.tickCount = 100;
            mob.setLastHurtByPlayer(bot.player);
            mob.setHealth(0);
            mob.die(level.damageSources().playerAttack(bot.player));
        }
    }

    private void collect() {
        for (int i = 0; i < now.size(); i++) {
            for (BlockPos pos : BlockPos.betweenClosed(place(i).offset(-3, -3, -3), place(i).offset(3, 20, 3))) {
                if (!(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest)) continue;
                for (int slot = 0; slot < chest.getContainerSize(); slot++) if (!chest.getItem(slot).isEmpty()) now.get(i).add(chest.getItem(slot).getItem());
                chest.clearContent();
            }
            for (BlockPos pos : BlockPos.betweenClosed(place(i).offset(-5, -9, -5), place(i).offset(5, 20, 5))) if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        all.addAll(now);
        now = new ArrayList<>();
        mobs.stream().map(level::getEntity).filter(java.util.Objects::nonNull).toList().forEach(Entity::discard);
    }

    private void done() {
        NeoForge.EVENT_BUS.unregister(joins);
        NeoForge.EVENT_BUS.unregister(drops);
        chunks(false);
        try {
            Here here = Here.ofBoss(bot.player, boss.type(), List.of(Spot.at(level, corner)));
            Drops known = LootTests.book(helper).of(boss, here).orElseThrow();
            LootTests.Report report = new LootTests.Report();
            long once = events.entrySet().stream().filter(one -> mobs.contains(one.getKey())).count();
            TestMod.LOG.info("[CMP] {} died {} times in the world, the game noticed the drops of {}", boss.id(), all.size(), once);
            LootTests.judge(boss, known, "world", 1, all, false, report);
            boolean onlyOwn = boss.files().map(files -> files.entry().onlyOwnLoot()).orElse(false);
            that(onlyOwn == (once == 0) || IN_TIME.contains(boss.id().toString()) && !onlyOwn, boss.id() + ": the file says only_own_loot " + onlyOwn + ", but the game has noticed " + once);
            report.done("world-" + boss.id().getPath());
            helper.succeed();
        } finally {
            bot.close();
        }
    }
}
