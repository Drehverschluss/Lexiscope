package com.drehverschluss.lexiscope.codex;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;

/** The groups normal mobs are sorted into. */
public enum MobKind {
    HOSTILE, ANIMALS, WATER;

    /** Works for every mod: what the game itself treats as an enemy is hostile, what lives in water is water, the rest are animals (also golems and villagers). */
    static MobKind of(Mob mob) {
        MobCategory category = mob.getType().getCategory();
        if (mob instanceof Enemy || category == MobCategory.MONSTER) return HOSTILE;
        if (mob instanceof WaterAnimal) return WATER;
        return switch (category) {
            case WATER_CREATURE, UNDERGROUND_WATER_CREATURE, WATER_AMBIENT, AXOLOTLS -> WATER;
            default -> ANIMALS;
        };
    }
}
