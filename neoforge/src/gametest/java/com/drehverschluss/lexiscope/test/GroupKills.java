package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.server.CodexServer;
import dev.shadowsoffire.apotheosis.mobs.registries.EliteRegistry;
import dev.shadowsoffire.apotheosis.mobs.registries.InvaderRegistry;
import dev.shadowsoffire.apotheosis.mobs.types.Elite;
import dev.shadowsoffire.apotheosis.mobs.types.Invader;
import dev.shadowsoffire.apotheosis.tiers.GenContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.Item;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** The entries for elites, invaders, Brutal Bosses and renegades against real ones: are they recognized when they die, and do their rows fit. */
final class GroupKills {
    private static final int TIER = 2;

    private GroupKills() {}

    private interface Maker {
        Mob make(ServerLevel level, BlockPos place, Bot bot, int index) throws ReflectiveOperationException;
    }

    static void register() {
        if (LootTests.APOTHEOSIS) {
            TestList.add("groups_elites", helper -> run(helper, "elites", Apotheosis::elite));
            TestList.add("groups_invaders", helper -> run(helper, "invaders", Apotheosis::invader));
        }
        if (ModList.get().isLoaded("brutalbosses")) TestList.add("groups_brutal_bosses", helper -> run(helper, "brutal_bosses", GroupKills::brutal));
        if (ModList.get().isLoaded("renegades")) TestList.add("groups_renegades", helper -> run(helper, "renegades", GroupKills::renegade));
    }

    /** Only touched with Apotheosis. */
    private static final class Apotheosis {
        static Mob elite(ServerLevel level, BlockPos place, Bot bot, int index) {
            List<Elite> all = new ArrayList<>(EliteRegistry.INSTANCE.getValues());
            Elite elite = all.get(index % all.size());
            Mob mob = (Mob) elite.getEntities().get(0).value().create(level);
            mob.moveTo(place, 0, 0);
            elite.transformMiniboss(level, mob, GenContext.forPlayer(bot.player));
            return mob;
        }

        static Mob invader(ServerLevel level, BlockPos place, Bot bot, int index) {
            List<Invader> all = new ArrayList<>(InvaderRegistry.INSTANCE.getValues());
            return all.get(index % all.size()).createBoss(level, place, GenContext.forPlayer(bot.player));
        }
    }

    private static Mob renegade(ServerLevel level, BlockPos place, Bot bot, int index) {
        List<EntityType<?>> all = BuiltInRegistries.ENTITY_TYPE.stream().filter(type -> BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace().equals("renegades") && type.create(level) instanceof Mob).toList();
        Mob mob = (Mob) all.get(index % all.size()).create(level);
        mob.moveTo(place, 0, 0);
        EventHooks.finalizeMobSpawn(mob, level, new DifficultyInstance(Difficulty.HARD, 2_000_000, 4_000_000, 1), MobSpawnType.NATURAL, null);
        return mob;
    }

    /** The mod puts them into the world by itself, so the first one that wants to join is taken. */
    private static Mob brutal(ServerLevel level, BlockPos place, Bot bot, int index) throws ReflectiveOperationException {
        Class<?> manager = Class.forName("com.brutalbosses.entity.BossTypeManager"), type = Class.forName("com.brutalbosses.entity.BossType");
        List<?> all = List.copyOf(((Map<?, ?>) manager.getField("bosses").get(manager.getField("instance").get(null))).values());
        List<Mob> made = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> joins = event -> {
            if (!(event.getEntity() instanceof Mob mob)) return;
            made.add(mob);
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, joins);
        try {
            Class.forName("com.brutalbosses.entity.BossSpawnHandler").getMethod("spawnBoss", net.minecraft.world.level.ServerLevelAccessor.class, BlockPos.class, type, net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity.class)
                    .invoke(null, level, place, all.get(index % all.size()), null);
        } finally {
            NeoForge.EVENT_BUS.unregister(joins);
        }
        return made.isEmpty() ? null : made.getFirst();
    }

    private static void run(GameTestHelper helper, String name, Maker maker) {
        ServerLevel level = helper.getLevel();
        BlockPos place = helper.absolutePos(new BlockPos(0, 2, 0));
        CodexServer server = TestList.server(helper);
        CodexMob group = TestList.codex(helper).get(TestList.id("lexiscope:lexiscope_group/" + name)).orElseThrow(() -> new IllegalStateException("no entry " + name));
        List<Set<Item>> all = new ArrayList<>();
        Set<ResourceLocation> kinds = new HashSet<>();
        LootTests.Report report = new LootTests.Report();
        try (Bot bot = new Bot(level, "LexiGroup", place.getCenter())) {
            LootTests.prepare(bot, TIER);
            // Killed in the world like any other mob, one of each kind.
            int before = 0;
            for (int i = 0; i < 12; i++) {
                Mob mob = maker.make(level, place, bot, i);
                if (mob == null) continue;
                that(level.addFreshEntity(mob), mob + " is in the world");
                int own = server.progress(bot.id(), BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType())).kills();
                mob.setHealth(1);
                for (int hit = 0; hit < 20 && !mob.isDeadOrDying(); hit++) Bot.hit(mob, level.damageSources().playerAttack(bot.player), 1_000_000);
                that(mob.isDeadOrDying(), mob + " is dead");
                equal(server.progress(bot.id(), group.id()).kills(), ++before, "kills of " + group.id() + " after " + mob);
                equal(server.progress(bot.id(), BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType())).kills(), own + 1, "kills of the mob itself");
                kinds.add(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()));
                mob.discard();
            }
            that(before > 3, "enough of them: " + before);
            Here here = Here.of(bot.player, group.type());
            Drops drops = LootTests.book(helper).of(group, here).orElseThrow();
            TestMod.LOG.info("[CMP] {}: {} kills counted, kinds {}, rows {}", group.id(), before, kinds, drops.rows().stream().map(row -> row.look().name() + " " + row.chance().map(p -> String.format("%.4f%%", p * 100)).orElse("-") + " " + row.items().size()).toList());
            Set<Item> shown = drops.rows().stream().filter(row -> row.look().name().equals("lexiscope.row.worn_gear") || row.look().name().equals("lexiscope.row.affix_gear")).flatMap(row -> row.items().stream()).map(item -> item.item().getItem()).collect(Collectors.toSet());
            Set<Item> worn = new HashSet<>();
            try (LootTests.Watch watch = new LootTests.Watch()) {
                for (int i = 0; i < LootTests.KILLS; i++) {
                    watch.items.clear();
                    Mob mob;
                    // Brutal Bosses are caught on their way into the world.
                    mob = maker.make(level, place, bot, i);
                    if (mob == null) mob = watch.mob;
                    if (mob == null) continue;
                    Mob body = mob;
                    here.mobLevel().ifPresent(levels -> com.drehverschluss.lexiscope.strength.StrengthSources.setLevel(body, (int) levels.min()));
                    if (name.equals("renegades")) for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) if (!mob.getItemBySlot(slot).isEmpty()) worn.add(mob.getItemBySlot(slot).getItem());
                    all.add(LootTests.drops(mob, bot, level, watch).stream().map(item -> item.getItem()).collect(Collectors.toSet()));
                    mob.discard();
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
            }
            if (name.equals("renegades")) {
                worn.removeAll(shown);
                equal(worn, Set.of(), "worn items the entry does not name");
            }
            LootTests.judge(group, drops, "group", TIER, all, false, report);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
        }
        // What the mobs drop themselves stands in their own entries.
        report.wrong.removeIf(line -> line.contains("nobody knows about it"));
        report.done("groups-" + name);
    }
}
