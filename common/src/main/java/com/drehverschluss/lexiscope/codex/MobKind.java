package com.drehverschluss.lexiscope.codex;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;

/** The groups normal mobs are sorted into. */
public enum MobKind implements StringRepresentable {
    HOSTILE, ANIMALS, WATER,
    /** Only entries that stand for several mobs, see {@link com.drehverschluss.lexiscope.data.GroupFiles}. */
    SPECIAL;

    public static final Codec<MobKind> CODEC = StringRepresentable.fromEnum(MobKind::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** A tag always wins. Without one this works for every mod: what the game itself treats as an enemy is hostile, what lives in water is water, the rest are animals (also golems and villagers). */
    static MobKind of(Mob mob) {
        for (MobKind kind : MobTags.KINDS.keySet()) if (mob.getType().is(MobTags.KINDS.get(kind))) return kind;
        MobCategory category = mob.getType().getCategory();
        if (mob instanceof Enemy || category == MobCategory.MONSTER) return HOSTILE;
        if (mob instanceof WaterAnimal) return WATER;
        return switch (category) {
            case WATER_CREATURE, UNDERGROUND_WATER_CREATURE, WATER_AMBIENT, AXOLOTLS -> WATER;
            default -> ANIMALS;
        };
    }
}
