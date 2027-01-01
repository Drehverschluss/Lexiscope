package com.drehverschluss.lexiscope.learn;

import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.FoundBy;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.bossevents.CustomBossEvent;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * The last way to notice a boss: a boss bar on the screen of a player that has the name of a mob nearby and goes down with its health. Raids and bars of commands have
 * other names. Server thread only.
 */
public final class BossBarWatch {
    private static final double DISTANCE = 128;
    /** Bars nobody has looked at yet, and the mobs that could belong to a bar. */
    private static final Set<ServerBossEvent> NEW = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ServerBossEvent, Set<EntityType<?>>> OPEN = new WeakHashMap<>();

    private BossBarWatch() {}

    /** A player sees this bar now, called by the mixin. */
    public static void shown(ServerBossEvent bar) {
        if (!(bar instanceof CustomBossEvent) && !OPEN.containsKey(bar)) NEW.add(bar);
    }

    public static void clear() {
        NEW.clear();
        OPEN.clear();
    }

    /** @return mobs that turned out to be bosses */
    public static Set<ResourceLocation> look(Codex codex) {
        if (!NEW.isEmpty()) {
            Map<String, Set<EntityType<?>>> names = new HashMap<>();
            for (CodexMob mob : codex.mobs()) if (!mob.isBoss() && mob.foundBy() != FoundBy.NOT_BOSS_TAG) names.computeIfAbsent(mob.type().getDescription().getString(), key -> new HashSet<>()).add(mob.type());
            for (ServerBossEvent bar : List.copyOf(NEW)) {
                Set<EntityType<?>> types = names.get(bar.getName().getString());
                if (types != null) OPEN.put(bar, types);
            }
            NEW.clear();
        }
        Set<ResourceLocation> bosses = new HashSet<>();
        OPEN.entrySet().removeIf(entry -> {
            ServerBossEvent bar = entry.getKey();
            for (ServerPlayer player : bar.getPlayers()) {
                for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(DISTANCE), mob -> entry.getValue().contains(mob.getType()))) {
                    float share = mob.getHealth() / mob.getMaxHealth();
                    // Somebody with a name of its own is a special one, not every mob of its kind. And full bars look all the same.
                    if (mob.hasCustomName() || !mob.isAlive() || share > 0.999F || Math.abs(share - bar.getProgress()) > 0.02F) continue;
                    bosses.add(EntityType.getKey(mob.getType()));
                    return true;
                }
            }
            return false;
        });
        return bosses;
    }
}
