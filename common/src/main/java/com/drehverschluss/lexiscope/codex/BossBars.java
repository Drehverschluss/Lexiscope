package com.drehverschluss.lexiscope.codex;

import com.drehverschluss.lexiscope.Constants;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Finds bosses by their boss bar, without a fight: a mob class that owns a {@link BossEvent} belongs to a boss. Some mods have the bar in a base class all their
 * mobs extend, so a class only counts while few kinds of mobs share it.
 */
final class BossBars {
    /** With more kinds of mobs than this, the class says nothing about a single one of them. */
    static final int MOST_KINDS = 5;

    private final Map<Class<?>, Boolean> classes = new HashMap<>();
    private final Map<Class<?>, Set<EntityType<?>>> owners = new HashMap<>();

    void add(EntityType<?> type, Class<?> mob) {
        for (Class<?> one = mob; one != null && one != Mob.class; one = one.getSuperclass()) {
            if (classes.computeIfAbsent(one, BossBars::hasBar)) owners.computeIfAbsent(one, key -> new HashSet<>()).add(type);
        }
    }

    /** Ask after all mobs are added. */
    Set<EntityType<?>> bosses() {
        Set<EntityType<?>> bosses = new HashSet<>();
        owners.values().stream().filter(types -> types.size() <= MOST_KINDS).forEach(bosses::addAll);
        return bosses;
    }

    private static boolean hasBar(Class<?> one) {
        try {
            for (Field field : one.getDeclaredFields()) if (BossEvent.class.isAssignableFrom(field.getType())) return true;
        } catch (RuntimeException | LinkageError e) {
            // A field of a class that is not there, for example of an optional mod.
            Constants.LOG.debug("Lexiscope: can't look into {}", one.getName(), e);
        }
        return false;
    }
}
