package com.drehverschluss.lexiscope.mixin;

import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What a mob puts on when it appears, and how likely it drops that. Changes nothing. */
@Mixin(Mob.class)
public interface MobAccessor {
    @Invoker("populateDefaultEquipmentSlots")
    void lexiscope$equip(RandomSource random, DifficultyInstance difficulty);

    @Invoker("getEquipmentDropChance")
    float lexiscope$dropChance(EquipmentSlot slot);
}
